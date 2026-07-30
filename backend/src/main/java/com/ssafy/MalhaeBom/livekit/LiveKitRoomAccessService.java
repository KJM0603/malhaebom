package com.ssafy.MalhaeBom.livekit;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.debate.domain.DebateRoom;
import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomSessionRepository;
import com.ssafy.MalhaeBom.group.domain.GroupMemberId;
import com.ssafy.MalhaeBom.group.repository.GroupMemberRepository;
import com.ssafy.MalhaeBom.livekit.dto.LiveKitTokenResponse;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 토론방과 그룹 권한을 확인한 뒤 현재 토론 상태에 맞는 LiveKit 토큰을 발급한다. */
@Service
@RequiredArgsConstructor
public class LiveKitRoomAccessService {

  private final CurrentUserIdProvider currentUserIdProvider;
  private final DebateRoomRepository debateRoomRepository;
  private final DebateRoomSessionRepository sessionRepository;
  private final GroupMemberRepository groupMemberRepository;
  private final LiveKitTokenService tokenService;
  private final LiveKitProperties properties;

  public LiveKitTokenResponse issueToken(Long debateRoomId) {
    DebateRoom room = debateRoomRepository.findById(debateRoomId)
        .orElseThrow(() -> new BusinessException(ErrorCode.DEBATE_ROOM_NOT_FOUND));
    DebateRoomSession session = sessionRepository.findById(debateRoomId)
        .orElseThrow(() -> new BusinessException(ErrorCode.DEBATE_ROOM_SESSION_NOT_FOUND));
    Long userId = currentUserIdProvider.currentUserId();
    ParticipantType participantType = resolveParticipantType(room, session, userId);
    boolean canPublish = canPublish(session, participantType);
    String token = tokenService.createJoinToken(debateRoomId, userId, participantType, canPublish);

    return new LiveKitTokenResponse(
        properties.serverUrl(),
        token,
        tokenService.roomName(debateRoomId),
        tokenService.identity(userId),
        properties.tokenTtlSeconds());
  }

  private ParticipantType resolveParticipantType(
      DebateRoom room, DebateRoomSession session, Long userId) {
    Optional<DebateRoomSession.Member> member = session.getMembers().stream()
        .filter(candidate -> userId.equals(candidate.getUserId()))
        .findFirst();
    if (member.isPresent()) {
      return DebateRoomSession.ROLE_PARTICIPANT.equals(member.get().getRole())
          ? ParticipantType.PARTICIPANT
          : ParticipantType.SPECTATOR;
    }

    boolean groupMember = groupMemberRepository.existsById(new GroupMemberId(userId, room.getGroupId()));
    if (!groupMember) {
      throw new BusinessException(ErrorCode.DEBATE_NOT_IN_ROOM);
    }
    return ParticipantType.SPECTATOR;
  }

  private boolean canPublish(DebateRoomSession session, ParticipantType participantType) {
    return participantType == ParticipantType.PARTICIPANT
        && (DebateRoomSession.STATUS_WAITING.equals(session.getStatus())
            || DebateRoomSession.STATUS_PREPARING.equals(session.getStatus())
            || DebateRoomSession.STATUS_IN_PROGRESS.equals(session.getStatus()));
  }
}
