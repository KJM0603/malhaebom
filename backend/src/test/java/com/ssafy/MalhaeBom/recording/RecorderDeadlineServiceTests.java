package com.ssafy.MalhaeBom.recording;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.debate.domain.DebateTranscript;
import com.ssafy.MalhaeBom.debate.repository.DebateTranscriptRepository;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class RecorderDeadlineServiceTests {

  private final DebateTranscriptRepository repository = mock(DebateTranscriptRepository.class);
  private final RecorderDeadlineService service = new RecorderDeadlineService(repository);

  @Test
  void extendsOnlyNonTerminalDeadlinesForTheRoom() {
    LocalDateTime deadline = LocalDateTime.of(2026, 1, 1, 0, 5);
    DebateTranscript pending = transcript(deadline);
    DebateTranscript recording = transcript(deadline);
    recording.markRecording();
    DebateTranscript completed = transcript(deadline);
    completed.recordResult(1, "job", "COMPLETED", "done", null, "ko", "model");
    when(repository.findAllByDebateRoomId(10L))
        .thenReturn(List.of(pending, recording, completed));

    service.extendNonTerminalDeadlines(10L, 90_000L);

    assertThat(pending.getRecordingDeadline()).isEqualTo(deadline.plusMinutes(1).plusSeconds(30));
    assertThat(recording.getRecordingDeadline()).isEqualTo(deadline.plusMinutes(1).plusSeconds(30));
    assertThat(completed.getRecordingDeadline()).isEqualTo(deadline);
    verify(repository).saveAll(List.of(pending, recording, completed));
  }

  @Test
  void ignoresNonPositivePauseDuration() {
    service.extendNonTerminalDeadlines(10L, 0L);

    verify(repository, org.mockito.Mockito.never()).findAllByDebateRoomId(10L);
  }

  private DebateTranscript transcript(LocalDateTime deadline) {
    DebateTranscript transcript = DebateTranscript.create(
        1L, LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 1, 0, 1));
    transcript.assignRecording("recording-" + System.identityHashCode(transcript), deadline);
    return transcript;
  }
}
