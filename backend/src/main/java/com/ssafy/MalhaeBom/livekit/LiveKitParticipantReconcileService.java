package com.ssafy.MalhaeBom.livekit;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomSessionRepository;
import com.ssafy.MalhaeBom.debate.service.DebateControlExecutor;
import com.ssafy.MalhaeBom.debate.service.DebateRoomAccessService;
import com.ssafy.MalhaeBom.debate.service.DebateRoomLockRegistry;
import com.ssafy.MalhaeBom.debate.service.DebateMediaReconcileSynchronizer;
import com.ssafy.MalhaeBom.livekit.exception.LiveKitControlException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 참가자의 LiveKit 연결·재연결 직후 현재 토론 상태의 mute 정책을 새 트랙에 다시 적용한다. */
@Service
@RequiredArgsConstructor
public class LiveKitParticipantReconcileService {

  private final CurrentUserIdProvider currentUserIdProvider;
  private final DebateRoomSessionRepository sessionRepository;
  private final DebateRoomAccessService roomAccessService;
  private final DebateControlExecutor controlExecutor;
  private final DebateRoomLockRegistry roomLockRegistry;
  private final LiveKitParticipantRoleService participantRoleService;
  private final DebateMediaReconcileSynchronizer mediaReconcileSynchronizer;

  public void reconcile(Long debateRoomId) {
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
          if (!participant) {
            throw new BusinessException(ErrorCode.DEBATE_NOT_PARTICIPANT);
          }
          try {
            controlExecutor.reconcileParticipantOrThrow(session, userId);
            mediaReconcileSynchronizer.register(debateRoomId);
          } catch (LiveKitControlException exception) {
            try {
              participantRoleService.revokeParticipantConnection(debateRoomId, userId);
            } catch (LiveKitControlException revokeFailure) {
              exception.addSuppressed(revokeFailure);
            }
            throw new BusinessException(ErrorCode.DEBATE_MEDIA_CONTROL_FAILED);
          }
        });
  }
}
