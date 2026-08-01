package com.ssafy.MalhaeBom.evaluation;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.debate.domain.DebateTranscriptStatus;
import com.ssafy.MalhaeBom.debate.repository.DebateTranscriptRepository;
import com.ssafy.MalhaeBom.recording.RecordingResultService.TranscriptCompletedEvent;
import com.ssafy.MalhaeBom.report.repository.FinalReportRepository;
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
      transcriptRepository, finalReportRepository, executionService);

  @Test
  void startsEvaluationOnlyAfterEveryTranscriptIsCompleted() {
    when(transcriptRepository.findDebateRoomIdByTranscriptId(31L))
        .thenReturn(Optional.of(7L));
    when(transcriptRepository.countByDebateRoomId(7L)).thenReturn(6L);
    when(transcriptRepository.countByDebateRoomIdAndStatus(
        7L, DebateTranscriptStatus.COMPLETED)).thenReturn(6L);
    when(finalReportRepository.existsById(7L)).thenReturn(false);

    listener.afterTranscriptCompleted(new TranscriptCompletedEvent(31L));

    verify(executionService).execute(7L);
  }

  @Test
  void doesNotStartEvaluationWhileAnyTranscriptIsIncomplete() {
    when(transcriptRepository.findDebateRoomIdByTranscriptId(31L))
        .thenReturn(Optional.of(7L));
    when(transcriptRepository.countByDebateRoomId(7L)).thenReturn(6L);
    when(transcriptRepository.countByDebateRoomIdAndStatus(
        7L, DebateTranscriptStatus.COMPLETED)).thenReturn(5L);

    listener.afterTranscriptCompleted(new TranscriptCompletedEvent(31L));

    verify(executionService, never()).execute(7L);
  }
}
