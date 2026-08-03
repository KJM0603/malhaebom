package com.ssafy.MalhaeBom.support.service;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.debate.domain.DebateRoom;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRepository;
import com.ssafy.MalhaeBom.debate.service.DebateRoomAccessService;
import com.ssafy.MalhaeBom.notification.domain.Notification;
import com.ssafy.MalhaeBom.notification.dto.HelpRequestNotificationEvent;
import com.ssafy.MalhaeBom.notification.repository.NotificationRepository;
import com.ssafy.MalhaeBom.support.domain.HelpRequestLog;
import com.ssafy.MalhaeBom.support.dto.CreateHelpRequest;
import com.ssafy.MalhaeBom.support.dto.CreateHelpRequestResponse;
import com.ssafy.MalhaeBom.support.repository.HelpRequestLogRepository;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.domain.UserRole;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class HelpRequestService {

  private static final String NOTIFICATION_TYPE = "HELP_REQUEST";

  private final CurrentUserIdProvider currentUserIdProvider;
  private final UserRepository userRepository;
  private final DebateRoomRepository debateRoomRepository;
  private final DebateRoomAccessService debateRoomAccessService;
  private final HelpRequestLogRepository helpRequestLogRepository;
  private final NotificationRepository notificationRepository;
  private final ApplicationEventPublisher eventPublisher;

  public HelpRequestService(
      CurrentUserIdProvider currentUserIdProvider,
      UserRepository userRepository,
      DebateRoomRepository debateRoomRepository,
      DebateRoomAccessService debateRoomAccessService,
      HelpRequestLogRepository helpRequestLogRepository,
      NotificationRepository notificationRepository,
      ApplicationEventPublisher eventPublisher) {
    this.currentUserIdProvider = currentUserIdProvider;
    this.userRepository = userRepository;
    this.debateRoomRepository = debateRoomRepository;
    this.debateRoomAccessService = debateRoomAccessService;
    this.helpRequestLogRepository = helpRequestLogRepository;
    this.notificationRepository = notificationRepository;
    this.eventPublisher = eventPublisher;
  }

  @Transactional
  public CreateHelpRequestResponse create(Long debateRoomId, CreateHelpRequest request) {
    User student = getCurrentStudent();
    DebateRoom debateRoom =
        debateRoomRepository
            .findById(debateRoomId)
            .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
    // 발언 슬롯 배정(debate_room_role)은 토론 시작 시점에만 생기므로 관전자와 슬롯 없는
    // 참가자가 호출하지 못했다. 토론방 접근 권한과 같은 기준(그룹 소유자·구성원)으로 맞춘다.
    if (!debateRoomAccessService.canAccess(debateRoomId, student.getId())) {
      throw new BusinessException(ErrorCode.FORBIDDEN);
    }

    Long targetTeacherUserId = debateRoom.getGroup().getOwnerUserId();
    String reason = request.reason().trim();
    String etcText = normalizeOptionalText(request.etcText());
    HelpRequestLog helpRequest =
        helpRequestLogRepository.save(
            new HelpRequestLog(
                reason, etcText, debateRoomId, student.getId(), targetTeacherUserId));
    Notification notification =
        notificationRepository.save(
            new Notification(
                NOTIFICATION_TYPE,
                helpRequest.getId(),
                student.getRealName() + " 학생이 교사를 호출했습니다.",
                targetTeacherUserId));

    eventPublisher.publishEvent(
        new HelpRequestNotificationEvent(
            targetTeacherUserId,
            notification.getId(),
            helpRequest.getId(),
            debateRoomId,
            debateRoom.getRoomName(),
            student.getId(),
            student.getRealName(),
            reason,
            etcText,
            helpRequest.getCreatedAt()));
    return CreateHelpRequestResponse.from(helpRequest);
  }

  private User getCurrentStudent() {
    User user =
        userRepository
            .findById(currentUserIdProvider.currentUserId())
            .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
    if (user.isWithdrawn()) {
      throw new BusinessException(ErrorCode.ACCOUNT_WITHDRAWN);
    }
    if (user.getRole() != UserRole.ROLE_STUDENT) {
      throw new BusinessException(ErrorCode.FORBIDDEN);
    }
    return user;
  }

  private String normalizeOptionalText(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    return value.trim();
  }
}
