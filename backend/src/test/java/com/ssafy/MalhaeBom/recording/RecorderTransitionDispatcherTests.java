package com.ssafy.MalhaeBom.recording;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.ssafy.MalhaeBom.debate.domain.DebateTranscript;
import com.ssafy.MalhaeBom.debate.repository.DebateTranscriptRepository;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class RecorderTransitionDispatcherTests {
  private final RecorderClient client = mock(RecorderClient.class);
  private final DebateTranscriptRepository repository = mock(DebateTranscriptRepository.class);
  private final RecorderProperties properties =
      new RecorderProperties(
          "http://localhost:8000", "be", "ai",
          100, 100, 1, 50, 100, 1, 120, 250);

  @Test
  void persistsTranscriptFailureWhenTransitionDeliveryIsExhausted() {
    RecorderTransitionDispatcher dispatcher =
        new RecorderTransitionDispatcher(client, properties, repository);
    DebateTranscript transcript = DebateTranscript.create(
        1L, LocalDateTime.now(), LocalDateTime.now());
    transcript.assignRecording("session:1:1", null);
    when(client.transition(any(), any())).thenThrow(new IllegalStateException("offline"));
    when(client.cancelAfterTransitionFailure(any(), any())).thenReturn(
        new RecorderClient.EventResponse("STOPPED", "cancel", null));
    when(repository.findAllByRecordingIdStartingWith("session:"))
        .thenReturn(List.of(transcript));

    assertThat(dispatcher.dispatch(10L, "session", 2L, Instant.now(), List.of()))
        .isFalse();

    assertThat(transcript.getStatus().name()).isEqualTo("FAILED");
    verify(repository).saveAll(List.of(transcript));
    verify(client, times(2)).transition(any(), any());
    verify(client, times(1)).cancelAfterTransitionFailure(any(), any());
    verify(client, never()).cancel(any(), any());
  }

  @Test
  void treatsPausedRecorderTransitionAsAppliedWithoutCancellingTheSession() {
    RecorderTransitionDispatcher dispatcher =
        new RecorderTransitionDispatcher(client, properties, repository);
    when(client.transition(any(), any()))
        .thenReturn(new RecorderClient.EventResponse("PAUSED", "transition", null));

    assertThat(dispatcher.dispatch(10L, "session", 3L, Instant.now(), List.of()))
        .isTrue();

    verify(client, never()).cancelAfterTransitionFailure(any(), any());
    verify(repository, never()).findAllByRecordingIdStartingWith(any());
  }
}
