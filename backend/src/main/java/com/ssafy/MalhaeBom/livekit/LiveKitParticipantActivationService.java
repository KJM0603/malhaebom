package com.ssafy.MalhaeBom.livekit;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomSessionRepository;
import com.ssafy.MalhaeBom.debate.service.DebateRoomAccessService;
import com.ssafy.MalhaeBom.debate.service.DebateRoomLockRegistry;
import com.ssafy.MalhaeBom.debate.service.DebateMediaReconcileSynchronizer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * publish 불가 join token으로 연결된 사용자를 현재 Redis 참가자 역할과 대조한 뒤 해당 연결에만
 * publish 권한을 부여한다.
 */
@Service
@RequiredArgsConstructor
public class LiveKitParticipantActivationService {

  private static final int MAX_ATTEMPTS = 3;
  private static final long RETRY_DELAY_MILLIS = 100L;

  private final CurrentUserIdProvider currentUserIdProvider;
  private final DebateRoomSessionRepository sessionRepository;
  private final DebateRoomAccessService roomAccessService;
  private final DebateRoomLockRegistry roomLockRegistry;
  private final LiveKitTokenService tokenService;
  private final LiveKitRoomAdminClient roomAdminClient;
  private final DebateMediaReconcileSynchronizer mediaReconcileSynchronizer;

  public void activate(Long debateRoomId) {
    Long userId = currentUserIdProvider.currentUserId();
    roomLockRegistry.withLock(
        debateRoomId,
        () -> {
          if (!roomAccessService.canAccess(debateRoomId, userId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
          }
          DebateRoomSession session =
              sessionRepository
                  .findById(debateRoomId)
                  .orElseThrow(
                      () -> new BusinessException(ErrorCode.DEBATE_ROOM_SESSION_NOT_FOUND));
          boolean participant =
              session.getMembers().stream()
                  .anyMatch(
                      member ->
                          userId.equals(member.getUserId())
                              && DebateRoomSession.ROLE_PARTICIPANT.equals(member.getRole()));
          boolean activeState =
              DebateRoomSession.STATUS_WAITING.equals(session.getStatus())
                  || DebateRoomSession.STATUS_PREPARING.equals(session.getStatus())
                  || DebateRoomSession.STATUS_IN_PROGRESS.equals(session.getStatus());
          if (!participant || !activeState) {
            throw new BusinessException(ErrorCode.DEBATE_NOT_PARTICIPANT);
          }

          String roomName = tokenService.roomName(debateRoomId);
          String identity = tokenService.identity(userId);
          for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            if (roomAdminClient.updateParticipantPermission(roomName, identity, true)) {
              mediaReconcileSynchronizer.register(debateRoomId);
              return;
            }
            if (attempt < MAX_ATTEMPTS) {
              sleepBeforeRetry();
            }
          }
          throw new BusinessException(ErrorCode.DEBATE_MEDIA_CONTROL_FAILED);
        });
  }

  private void sleepBeforeRetry() {
    try {
      Thread.sleep(RETRY_DELAY_MILLIS);
    } catch (InterruptedException exception) {
      Thread.currentThread().interrupt();
      throw new BusinessException(ErrorCode.DEBATE_MEDIA_CONTROL_FAILED);
    }
  }
}
