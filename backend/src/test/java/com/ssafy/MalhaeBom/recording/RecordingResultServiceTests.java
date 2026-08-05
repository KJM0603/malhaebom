package com.ssafy.MalhaeBom.recording;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.ssafy.MalhaeBom.common.exception.RecordingCallbackConflictException;
import com.ssafy.MalhaeBom.common.exception.RecordingTerminalImmutableException;
import com.ssafy.MalhaeBom.debate.domain.DebateTranscript;
import com.ssafy.MalhaeBom.debate.repository.DebateTranscriptRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

class RecordingResultServiceTests {
  private final DebateTranscriptRepository repository = mock(DebateTranscriptRepository.class);
  private final ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);
  private final RecordingResultService service = new RecordingResultService(repository,
      new RecorderProperties(
          "http://localhost:8000", "be", "ai",
          100, 100, 1, 50, 100, 1, 120, 250), eventPublisher, new SimpleMeterRegistry());

  @Test
  void rejectsCallbackForDifferentRecording() {
    DebateTranscript transcript = DebateTranscript.create(1L, LocalDateTime.now(), LocalDateTime.now());
    transcript.assignRecording("recording-1", LocalDateTime.now().plusMinutes(1));
    when(repository.findByIdForUpdate(7L)).thenReturn(Optional.of(transcript));

    assertThatThrownBy(() -> service.apply(new RecordingResultService.Result(
        7L, "recording-2", 1, "job", "COMPLETED", "text", null, "ko", "whisper-1")))
        .isInstanceOf(RecordingCallbackConflictException.class);
  }

  @Test
  void appliesCompletedCallbackWithLockedTranscript() {
    DebateTranscript transcript = DebateTranscript.create(1L, LocalDateTime.now(), LocalDateTime.now());
    transcript.assignRecording("recording-1", LocalDateTime.now().plusMinutes(1));
    when(repository.findByIdForUpdate(7L)).thenReturn(Optional.of(transcript));

    service.apply(new RecordingResultService.Result(
        7L, "recording-1", 1, "job", "COMPLETED", "text", null, "ko", "whisper-1"));

    verify(repository).findByIdForUpdate(7L);
    org.assertj.core.api.Assertions.assertThat(transcript.getTranscriptContent()).isEqualTo("text");
    verify(eventPublisher).publishEvent(any(RecordingResultService.TranscriptFinalizedEvent.class));
  }

  @Test
  void publishesFinalizedEventOnFailedCallback() {
    DebateTranscript transcript = DebateTranscript.create(1L, LocalDateTime.now(), LocalDateTime.now());
    transcript.assignRecording("recording-1", LocalDateTime.now().plusMinutes(1));
    when(repository.findByIdForUpdate(7L)).thenReturn(Optional.of(transcript));

    service.apply(new RecordingResultService.Result(
        7L, "recording-1", 1, "job", "FAILED", null, "TRACK_NO_AUDIO", null, null));

    verify(eventPublisher).publishEvent(any(RecordingResultService.TranscriptFinalizedEvent.class));
  }

  @Test
  void refreshesDeadlineWhenTranscriptionStarts() {
    DebateTranscript transcript = DebateTranscript.create(
        1L, LocalDateTime.now(), LocalDateTime.now());
    transcript.assignRecording("recording-1", LocalDateTime.now().minusSeconds(1));
    when(repository.findByIdForUpdate(7L)).thenReturn(Optional.of(transcript));

    LocalDateTime before = LocalDateTime.now().plusSeconds(110);
    service.apply(new RecordingResultService.Result(
        7L, "recording-1", 1, "job", "TRANSCRIBING", null, null, "ko", "whisper-1"));

    assertThat(transcript.getRecordingDeadline()).isAfter(before);
  }

  @Test
  void unusedPendingTranscriptCanReceiveANewRecorderAttempt() {
    DebateTranscript transcript = DebateTranscript.create(
        1L, LocalDateTime.now(), LocalDateTime.now());

    transcript.assignRecording("old-session:1:1", null);
    transcript.assignRecording("new-session:1:1", null);

    assertThat(transcript.getRecordingId()).isEqualTo("new-session:1:1");
    assertThat(transcript.getStatus().name()).isEqualTo("PENDING");

    transcript.markRecording();
    assertThatThrownBy(() -> transcript.assignRecording("third-session:1:1", null))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void rejectsLateDifferentTerminalResultWithExplicitImmutableCode() {
    DebateTranscript transcript = DebateTranscript.create(
        1L, LocalDateTime.now(), LocalDateTime.now());
    transcript.assignRecording("recording-1", null);
    transcript.recordResult(1, "job", "COMPLETED", "done", null, "ko", "whisper-1");
    when(repository.findByIdForUpdate(7L)).thenReturn(Optional.of(transcript));

    assertThatThrownBy(() -> service.apply(new RecordingResultService.Result(
        7L, "recording-1", 1, "job", "FAILED", null, "LATE", null, null)))
        .isInstanceOf(RecordingTerminalImmutableException.class)
        .extracting(exception ->
            ((RecordingTerminalImmutableException) exception).errorCode().name())
        .isEqualTo("RECORDING_TERMINAL_IMMUTABLE");
  }
}
