package com.ssafy.MalhaeBom.evaluation;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.debate.domain.DebateTranscriptStatus;
import com.ssafy.MalhaeBom.debate.repository.DebateTranscriptRepository;
import com.ssafy.MalhaeBom.recording.RecordingResultService.TranscriptFinalizedEvent;
import com.ssafy.MalhaeBom.report.repository.FinalReportRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class EvaluationTriggerListenerTests {
  private final DebateTranscriptRepository transcriptRepository =
      Mockito.mock(DebateTranscriptRepository.class);
  private final FinalReportRepository finalReportRepository =
      Mockito.mock(FinalReportRepository.class);
  private final EvaluationExecutionService executionService =
      Mockito.mock(EvaluationExecutionService.class);
  private final EvaluationTriggerListener listener = new EvaluationTriggerListener(
      transcriptRepository, finalReportRepository, executionService, new SimpleMeterRegistry());

  @Test
  void startsEvaluationOnlyAfterEveryTranscriptIsCompleted() {
    when(transcriptRepository.findDebateRoomIdByTranscriptId(31L))
        .thenReturn(Optional.of(7L));
    when(transcriptRepository.countByDebateRoomId(7L)).thenReturn(6L);
    when(transcriptRepository.countByDebateRoomIdAndStatus(
        7L, DebateTranscriptStatus.COMPLETED)).thenReturn(6L);
    when(finalReportRepository.existsById(7L)).thenReturn(false);

    listener.afterTranscriptFinalized(new TranscriptFinalizedEvent(31L));

    verify(executionService).execute(7L);
  }

  @Test
  void doesNotStartEvaluationWhileAnyTranscriptIsIncomplete() {
    when(transcriptRepository.findDebateRoomIdByTranscriptId(31L))
        .thenReturn(Optional.of(7L));
    when(transcriptRepository.countByDebateRoomId(7L)).thenReturn(6L);
    when(transcriptRepository.countByDebateRoomIdAndStatus(
        7L, DebateTranscriptStatus.COMPLETED)).thenReturn(5L);

    listener.afterTranscriptFinalized(new TranscriptFinalizedEvent(31L));

    verify(executionService, never()).execute(7L);
  }

  @Test
  void startsEvaluationWhenRemainingTranscriptsFailed() {
    when(transcriptRepository.findDebateRoomIdByTranscriptId(31L))
        .thenReturn(Optional.of(7L));
    when(transcriptRepository.countByDebateRoomId(7L)).thenReturn(6L);
    when(transcriptRepository.countByDebateRoomIdAndStatus(
        7L, DebateTranscriptStatus.COMPLETED)).thenReturn(4L);
    when(transcriptRepository.countByDebateRoomIdAndStatus(
        7L, DebateTranscriptStatus.FAILED)).thenReturn(2L);
    when(finalReportRepository.existsById(7L)).thenReturn(false);

    listener.afterTranscriptFinalized(new TranscriptFinalizedEvent(31L));

    verify(executionService).execute(7L);
  }

  @Test
  void doesNotStartEvaluationWhenEveryTranscriptFailed() {
    when(transcriptRepository.findDebateRoomIdByTranscriptId(31L))
        .thenReturn(Optional.of(7L));
    when(transcriptRepository.countByDebateRoomId(7L)).thenReturn(6L);
    when(transcriptRepository.countByDebateRoomIdAndStatus(
        7L, DebateTranscriptStatus.FAILED)).thenReturn(6L);

    listener.afterTranscriptFinalized(new TranscriptFinalizedEvent(31L));

    verify(executionService, never()).execute(7L);
  }
}
