package com.ssafy.MalhaeBom.support.service;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.debate.domain.DebateRoom;
import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomSessionRepository;
import com.ssafy.MalhaeBom.livekit.LiveKitRoomAccessService;
import com.ssafy.MalhaeBom.livekit.dto.LiveKitTokenResponse;
import com.ssafy.MalhaeBom.notification.domain.Notification;
import com.ssafy.MalhaeBom.notification.repository.NotificationRepository;
import com.ssafy.MalhaeBom.support.domain.HelpRequestLog;
import com.ssafy.MalhaeBom.support.dto.HelpRequestEnterResponse;
import com.ssafy.MalhaeBom.support.repository.HelpRequestLogRepository;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.domain.UserRole;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 교사가 호출을 눌렀을 때 그 호출이 발생한 토론방으로 바로 연결한다. 호출 소유권을 확인하고, 방 상태를 판정하고,
 * 붙을 수 있으면 관전자 LiveKit 토큰까지 한 번에 돌려준다. 부수 효과로 해당 호출 알림을 읽음 처리한다.
 */
@Service
@RequiredArgsConstructor
public class HelpRequestEnterService {

  private static final String NOTIFICATION_TYPE = "HELP_REQUEST";
  private static final String ROOM_STATUS_DELETED = "DELETED";
  private static final String ROOM_STATUS_NOT_STARTED = "NOT_STARTED";

  private final CurrentUserIdProvider currentUserIdProvider;
  private final UserRepository userRepository;
  private final HelpRequestLogRepository helpRequestLogRepository;
  private final DebateRoomSessionRepository sessionRepository;
  private final NotificationRepository notificationRepository;
  private final LiveKitRoomAccessService liveKitRoomAccessService;

  @Transactional
  public HelpRequestEnterResponse enter(Long requestId) {
    Long teacherId = currentTeacherId();
    HelpRequestLog helpRequest =
        helpRequestLogRepository
            .findById(requestId)
            .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
    DebateRoom room = helpRequest.getDebateRoom();
    // 호출은 방이 속한 그룹의 담당 교사에게만 배달된다. 다른 교사가 요청 ID를 알아내도 입장 정보를 얻지 못한다.
    if (!teacherId.equals(room.getGroup().getOwnerUserId())) {
      throw new BusinessException(ErrorCode.FORBIDDEN);
    }

    String roomStatus = resolveRoomStatus(room);
    String blockedReason = resolveBlockedReason(roomStatus);
    boolean enterable = blockedReason == null;
    LiveKitTokenResponse livekit =
        enterable ? liveKitRoomAccessService.issueToken(room.getId()) : null;

    return new HelpRequestEnterResponse(
        helpRequest.getId(),
        room.getId(),
        room.getRoomName(),
        room.getDebateTopic(),
        helpRequest.getRequesterUserId(),
        helpRequest.getRequester().getRealName(),
        helpRequest.getReason(),
        helpRequest.getEtcText(),
        helpRequest.getCreatedAt(),
        roomStatus,
        enterable,
        blockedReason,
        markNotificationRead(teacherId, helpRequest.getId()),
        livekit);
  }

  /** 방이 지워졌거나 Redis 세션이 없으면 LiveKit 토큰을 발급할 수 없으므로 상태로 구분해 내려준다. */
  private String resolveRoomStatus(DebateRoom room) {
    if (room.getDeletedAt() != null) {
      return ROOM_STATUS_DELETED;
    }
    return sessionRepository
        .findById(room.getId())
        .map(DebateRoomSession::getStatus)
        .orElse(ROOM_STATUS_NOT_STARTED);
  }

  private String resolveBlockedReason(String roomStatus) {
    return switch (roomStatus) {
      case ROOM_STATUS_DELETED -> "삭제된 토론방입니다.";
      case ROOM_STATUS_NOT_STARTED -> "대기방이 열려 있지 않습니다.";
      case DebateRoomSession.STATUS_FINISHED -> "이미 종료된 토론입니다.";
      default -> null;
    };
  }

  private Long markNotificationRead(Long teacherId, Long requestId) {
    Optional<Notification> notification =
        notificationRepository.findFirstByRecipientUserIdAndTypeAndReferenceIdOrderByIdDesc(
            teacherId, NOTIFICATION_TYPE, requestId);
    notification.ifPresent(Notification::markRead);
    return notification.map(Notification::getId).orElse(null);
  }

  private Long currentTeacherId() {
    User user =
        userRepository
            .findById(currentUserIdProvider.currentUserId())
            .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
    if (user.isWithdrawn()) {
      throw new BusinessException(ErrorCode.ACCOUNT_WITHDRAWN);
    }
    if (user.getRole() != UserRole.ROLE_TEACHER) {
      throw new BusinessException(ErrorCode.FORBIDDEN);
    }
    return user.getId();
  }
}
