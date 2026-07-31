package com.ssafy.MalhaeBom.livekit;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.livekit.exception.LiveKitControlException;
import java.util.List;
import livekit.LivekitModels;
import org.junit.jupiter.api.Test;

class LiveKitParticipantRoleServiceTests {

  private final LiveKitTokenService tokenService = mock(LiveKitTokenService.class);
  private final LiveKitRoomAdminClient roomAdminClient = mock(LiveKitRoomAdminClient.class);
  private final LiveKitTrackRegistryService trackRegistryService =
      mock(LiveKitTrackRegistryService.class);
  private final LiveKitParticipantRoleService service =
      new LiveKitParticipantRoleService(tokenService, roomAdminClient, trackRegistryService);

  @Test
  void revokesPublishPermissionBeforeCompletingRoleDowngrade() {
    LivekitModels.ParticipantInfo participant = mock(LivekitModels.ParticipantInfo.class);
    when(participant.getIdentity()).thenReturn("user-20");
    when(tokenService.roomName(10L)).thenReturn("room-10");
    when(tokenService.identity(20L)).thenReturn("user-20");
    when(roomAdminClient.listParticipants("room-10")).thenReturn(List.of(participant));
    when(roomAdminClient.updateParticipantPermission("room-10", "user-20", false))
        .thenReturn(true);

    service.revokeParticipantConnection(10L, 20L);

    verify(roomAdminClient).updateParticipantPermission("room-10", "user-20", false);
    verify(trackRegistryService).delete(10L, 20L);
  }

  @Test
  void skipsPermissionUpdateWhenParticipantIsAlreadyDisconnected() {
    when(tokenService.roomName(10L)).thenReturn("room-10");
    when(tokenService.identity(20L)).thenReturn("user-20");
    when(roomAdminClient.listParticipants("room-10")).thenReturn(List.of());

    service.revokeParticipantConnection(10L, 20L);

    verify(roomAdminClient, never())
        .updateParticipantPermission("room-10", "user-20", false);
    verify(trackRegistryService).delete(10L, 20L);
  }

  @Test
  void rejectsRoleDowngradeWhenLiveKitCannotRevokePublishPermission() {
    LivekitModels.ParticipantInfo participant = mock(LivekitModels.ParticipantInfo.class);
    when(participant.getIdentity()).thenReturn("user-20");
    when(tokenService.roomName(10L)).thenReturn("room-10");
    when(tokenService.identity(20L)).thenReturn("user-20");
    when(roomAdminClient.listParticipants("room-10")).thenReturn(List.of(participant));
    when(roomAdminClient.updateParticipantPermission("room-10", "user-20", false))
        .thenReturn(false);

    assertThatThrownBy(() -> service.revokeParticipantConnection(10L, 20L))
        .isInstanceOf(LiveKitControlException.class);

    verify(trackRegistryService, never()).delete(10L, 20L);
  }

  @Test
  void restoresPublishPermissionForConnectedParticipant() {
    LivekitModels.ParticipantInfo participant = mock(LivekitModels.ParticipantInfo.class);
    when(participant.getIdentity()).thenReturn("user-20");
    when(tokenService.roomName(10L)).thenReturn("room-10");
    when(tokenService.identity(20L)).thenReturn("user-20");
    when(roomAdminClient.listParticipants("room-10")).thenReturn(List.of(participant));
    when(roomAdminClient.updateParticipantPermission("room-10", "user-20", true))
        .thenReturn(true);

    service.restoreParticipantConnection(10L, 20L);

    verify(roomAdminClient).updateParticipantPermission("room-10", "user-20", true);
  }
}
