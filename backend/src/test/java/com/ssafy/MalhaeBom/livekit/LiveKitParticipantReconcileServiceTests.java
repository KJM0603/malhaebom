package com.ssafy.MalhaeBom.livekit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomSessionRepository;
import com.ssafy.MalhaeBom.debate.service.DebateControlExecutor;
import com.ssafy.MalhaeBom.debate.service.DebateRoomAccessService;
import com.ssafy.MalhaeBom.debate.service.DebateRoomLockRegistry;
import com.ssafy.MalhaeBom.debate.service.DebateMediaReconcileSynchronizer;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class LiveKitParticipantReconcileServiceTests {

  private final CurrentUserIdProvider currentUserIdProvider = mock(CurrentUserIdProvider.class);
  private final DebateRoomSessionRepository sessionRepository =
      mock(DebateRoomSessionRepository.class);
  private final DebateRoomAccessService accessService = mock(DebateRoomAccessService.class);
  private final DebateControlExecutor controlExecutor = mock(DebateControlExecutor.class);
  private final LiveKitParticipantRoleService participantRoleService =
      mock(LiveKitParticipantRoleService.class);
  private final DebateMediaReconcileSynchronizer mediaReconcileSynchronizer =
      mock(DebateMediaReconcileSynchronizer.class);
  private final LiveKitParticipantReconcileService service =
      new LiveKitParticipantReconcileService(
          currentUserIdProvider,
          sessionRepository,
          accessService,
          controlExecutor,
          new DebateRoomLockRegistry(),
          participantRoleService,
          mediaReconcileSynchronizer);

  @Test
  void reappliesCurrentMediaPolicyOnlyForAnAuthorizedParticipant() {
    DebateRoomSession session = participantSession();
    when(currentUserIdProvider.currentUserId()).thenReturn(20L);
    when(accessService.canAccess(10L, 20L)).thenReturn(true);
    when(sessionRepository.findById(10L)).thenReturn(Optional.of(session));

    service.reconcile(10L);

    verify(controlExecutor).reconcileParticipantOrThrow(session, 20L);
    verify(mediaReconcileSynchronizer).register(10L);
  }

  @Test
  void rejectsAnOutsiderBeforeReadingTheSession() {
    when(currentUserIdProvider.currentUserId()).thenReturn(99L);

    assertThatThrownBy(() -> service.reconcile(10L))
        .isInstanceOfSatisfying(
            BusinessException.class,
            exception -> assertThat(exception.errorCode()).isEqualTo(ErrorCode.FORBIDDEN));

    verify(sessionRepository, never()).findById(10L);
  }

  @Test
  void revokesPublishPermissionWhenMediaPolicyReconciliationFails() {
    DebateRoomSession session = participantSession();
    when(currentUserIdProvider.currentUserId()).thenReturn(20L);
    when(accessService.canAccess(10L, 20L)).thenReturn(true);
    when(sessionRepository.findById(10L)).thenReturn(Optional.of(session));
    doThrow(new com.ssafy.MalhaeBom.livekit.exception.LiveKitControlException("failed"))
        .when(controlExecutor)
        .reconcileParticipantOrThrow(session, 20L);

    assertThatThrownBy(() -> service.reconcile(10L))
        .isInstanceOfSatisfying(
            BusinessException.class,
            exception ->
                assertThat(exception.errorCode())
                    .isEqualTo(ErrorCode.DEBATE_MEDIA_CONTROL_FAILED));

    verify(participantRoleService).revokeParticipantConnection(10L, 20L);
    verify(mediaReconcileSynchronizer, never()).register(10L);
  }

  private DebateRoomSession participantSession() {
    return DebateRoomSession.builder()
        .debateRoomId(10L)
        .status(DebateRoomSession.STATUS_IN_PROGRESS)
        .members(
            List.of(
                DebateRoomSession.Member.builder()
                    .userId(20L)
                    .role(DebateRoomSession.ROLE_PARTICIPANT)
                    .build()))
        .build();
  }
}
