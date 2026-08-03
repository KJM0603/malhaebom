package com.ssafy.MalhaeBom.livekit;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.debate.domain.DebateRoom;
import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomSessionRepository;
import com.ssafy.MalhaeBom.debate.service.DebateRoomAccessService;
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
  private final DebateRoomAccessService debateRoomAccessService;
  private final LiveKitTokenService tokenService;
  private final LiveKitProperties properties;

  public LiveKitTokenResponse issueToken(Long debateRoomId) {
    DebateRoom room = debateRoomRepository.findById(debateRoomId)
        .orElseThrow(() -> new BusinessException(ErrorCode.DEBATE_ROOM_NOT_FOUND));
    DebateRoomSession session = sessionRepository.findById(debateRoomId)
        .orElseThrow(() -> new BusinessException(ErrorCode.DEBATE_ROOM_SESSION_NOT_FOUND));
    Long userId = currentUserIdProvider.currentUserId();
    if (!debateRoomAccessService.canAccess(debateRoomId, userId)) {
      throw new BusinessException(ErrorCode.FORBIDDEN);
    }
    ParticipantType participantType = resolveParticipantType(session, userId);
    String token = tokenService.createJoinToken(
        debateRoomId, userId, participantType, participantType == ParticipantType.TEACHER);

    return new LiveKitTokenResponse(
        properties.serverUrl(),
        token,
        tokenService.roomName(debateRoomId),
        tokenService.identity(userId),
        properties.tokenTtlSeconds());
  }

  private ParticipantType resolveParticipantType(DebateRoomSession session, Long userId) {
    if (userId.equals(session.getTeacherUserId())) {
      return ParticipantType.TEACHER;
    }

    Optional<DebateRoomSession.Member> member = session.getMembers().stream()
        .filter(candidate -> userId.equals(candidate.getUserId()))
        .findFirst();
    if (member.isPresent()) {
      return DebateRoomSession.ROLE_PARTICIPANT.equals(member.get().getRole())
          ? ParticipantType.PARTICIPANT
          : ParticipantType.SPECTATOR;
    }

    return ParticipantType.SPECTATOR;
  }

}
