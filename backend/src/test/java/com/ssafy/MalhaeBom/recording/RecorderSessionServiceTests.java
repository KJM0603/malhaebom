package com.ssafy.MalhaeBom.recording;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.livekit.LiveKitTokenService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class RecorderSessionServiceTests {
  private final RecorderClient client = mock(RecorderClient.class);
  private final LiveKitTokenService tokenService = mock(LiveKitTokenService.class);
  private final RecorderProperties properties = new RecorderProperties(
      "http://ai:8000", "backend-to-ai", "ai-to-backend",
      2_000, 10_000, 2, 500, 1_000, 1, 300, 250);
  private final RecorderSessionService service = new RecorderSessionService(
      client, tokenService, properties);

  @Test
  void prepareRequiresMatchingEventAndAllAudioPumps() {
    when(tokenService.identity(1L)).thenReturn("user-1");
    when(tokenService.roomName(9L)).thenReturn("debate-9");
    when(tokenService.createRecorderJoinToken(eq(9L), any())).thenReturn("token");
    when(client.prepare(any())).thenAnswer(invocation -> {
      RecorderClient.PrepareRequest request = invocation.getArgument(0);
      java.time.Instant now = java.time.Instant.now();
      return new RecorderClient.PrepareResponse(
          "READY", request.eventId(), 1, 1, now, now);
    });

    assertDoesNotThrow(() -> service.prepare(9L, "session", List.of(1L)));
  }

  @Test
  void prepareRejectsWorkerClockOutsideConfiguredSkew() {
    when(tokenService.identity(1L)).thenReturn("user-1");
    when(tokenService.roomName(9L)).thenReturn("debate-9");
    when(tokenService.createRecorderJoinToken(eq(9L), any())).thenReturn("token");
    when(client.prepare(any())).thenAnswer(invocation -> {
      RecorderClient.PrepareRequest request = invocation.getArgument(0);
      java.time.Instant skewed = request.backendSentAt().plusSeconds(10);
      return new RecorderClient.PrepareResponse(
          "READY", request.eventId(), 1, 1, skewed, skewed);
    });

    assertThatThrownBy(() -> service.prepare(9L, "session", List.of(1L)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("not ready");
  }

  @Test
  void activateVerifiesWorkerManifestHash() {
    List<RecorderClient.Turn> turns = List.of(
        new RecorderClient.Turn(
            3L, 1L, "user-1", 1, "session:3:1", "pro", "찬성 입론"));
    when(client.activate(eq("session"), any())).thenAnswer(invocation -> {
      RecorderClient.ActivateRequest request = invocation.getArgument(1);
      assertThat(request.topic()).isEqualTo("토론 주제");
      assertThat(request.format()).isEqualTo("minsa");
      assertThat(request.turns().get(0).team()).isEqualTo("pro");
      assertThat(request.turns().get(0).role()).isEqualTo("찬성 입론");
      return new RecorderClient.EventResponse(
          "ARMED", request.eventId(),
          "084a9cdc52d4eb5c323f683c505f74237c6945594291da36715c7ecf0168174e");
    });

    assertThat(RecorderSessionService.manifestHash(turns))
        .isEqualTo("084a9cdc52d4eb5c323f683c505f74237c6945594291da36715c7ecf0168174e");
    assertDoesNotThrow(
        () -> service.activate(9L, "session", "토론 주제", "minsa", 0, 1, turns));
  }

  @Test
  void cancelRetriesWithTheSameIdempotencyEvent() {
    when(client.cancelWithTransitionTimeout(eq("session"), any()))
        .thenThrow(new IllegalStateException("temporary"))
        .thenAnswer(invocation -> {
          RecorderClient.CancelRequest request = invocation.getArgument(1);
          return new RecorderClient.EventResponse("STOPPED", request.eventId(), null);
        });

    service.cancel(9L, "session", "test");

    ArgumentCaptor<RecorderClient.CancelRequest> captor =
        ArgumentCaptor.forClass(RecorderClient.CancelRequest.class);
    verify(client, org.mockito.Mockito.times(2))
        .cancelWithTransitionTimeout(eq("session"), captor.capture());
    verify(client, never()).cancel(eq("session"), any());
    assertThat(captor.getAllValues().get(0).eventId())
        .isEqualTo(captor.getAllValues().get(1).eventId());
  }
}
