package com.ssafy.MalhaeBom.livekit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomSessionRepository;
import com.ssafy.MalhaeBom.debate.service.DebateRoomAccessService;
import com.ssafy.MalhaeBom.debate.service.DebateRoomLockRegistry;
import com.ssafy.MalhaeBom.debate.service.DebateMediaReconcileSynchronizer;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class LiveKitParticipantActivationServiceTests {

  private final CurrentUserIdProvider currentUserIdProvider = mock(CurrentUserIdProvider.class);
  private final DebateRoomSessionRepository sessionRepository =
      mock(DebateRoomSessionRepository.class);
  private final DebateRoomAccessService roomAccessService = mock(DebateRoomAccessService.class);
  private final LiveKitTokenService tokenService = mock(LiveKitTokenService.class);
  private final LiveKitRoomAdminClient roomAdminClient = mock(LiveKitRoomAdminClient.class);
  private final DebateMediaReconcileSynchronizer mediaReconcileSynchronizer =
      mock(DebateMediaReconcileSynchronizer.class);
  private final LiveKitParticipantActivationService service =
      new LiveKitParticipantActivationService(
          currentUserIdProvider,
          sessionRepository,
          roomAccessService,
          new DebateRoomLockRegistry(),
          tokenService,
          roomAdminClient,
          mediaReconcileSynchronizer);

  @Test
  void grantsPublishPermissionToConnectedServerVerifiedParticipant() {
    stubSession(DebateRoomSession.ROLE_PARTICIPANT, DebateRoomSession.STATUS_WAITING);
    when(tokenService.roomName(10L)).thenReturn("room-10");
    when(tokenService.identity(20L)).thenReturn("user-20");
    when(roomAdminClient.updateParticipantPermission("room-10", "user-20", true))
        .thenReturn(true);

    service.activate(10L);

    verify(roomAdminClient).updateParticipantPermission("room-10", "user-20", true);
    verify(mediaReconcileSynchronizer).register(10L);
  }

  @Test
  void rejectsSpectatorWithoutChangingLiveKitPermission() {
    stubSession(DebateRoomSession.ROLE_SPECTATOR, DebateRoomSession.STATUS_IN_PROGRESS);

    assertThatThrownBy(() -> service.activate(10L))
        .isInstanceOfSatisfying(
            BusinessException.class,
            exception ->
                assertThat(exception.errorCode()).isEqualTo(ErrorCode.DEBATE_NOT_PARTICIPANT));

    verify(roomAdminClient, never())
        .updateParticipantPermission(anyString(), anyString(), anyBoolean());
    verify(mediaReconcileSynchronizer, never()).register(10L);
  }

  @Test
  void retriesPermissionActivationThreeTimesBeforeFailing() {
    stubSession(DebateRoomSession.ROLE_PARTICIPANT, DebateRoomSession.STATUS_PREPARING);
    when(tokenService.roomName(10L)).thenReturn("room-10");
    when(tokenService.identity(20L)).thenReturn("user-20");
    when(roomAdminClient.updateParticipantPermission("room-10", "user-20", true))
        .thenReturn(false);

    assertThatThrownBy(() -> service.activate(10L))
        .isInstanceOfSatisfying(
            BusinessException.class,
            exception ->
                assertThat(exception.errorCode())
                    .isEqualTo(ErrorCode.DEBATE_MEDIA_CONTROL_FAILED));

    verify(roomAdminClient, times(3))
        .updateParticipantPermission("room-10", "user-20", true);
    verify(mediaReconcileSynchronizer, never()).register(10L);
  }

  private void stubSession(String role, String status) {
    DebateRoomSession session =
        DebateRoomSession.builder()
            .debateRoomId(10L)
            .status(status)
            .members(
                List.of(
                    DebateRoomSession.Member.builder()
                        .userId(20L)
                        .role(role)
                        .build()))
            .build();
    when(currentUserIdProvider.currentUserId()).thenReturn(20L);
    when(roomAccessService.canAccess(10L, 20L)).thenReturn(true);
    when(sessionRepository.findById(10L)).thenReturn(Optional.of(session));
  }
}
