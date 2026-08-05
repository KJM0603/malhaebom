package com.ssafy.MalhaeBom.evaluation;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.debate.domain.DebateTranscriptStatus;
import com.ssafy.MalhaeBom.debate.repository.DebateTranscriptRepository;
import com.ssafy.MalhaeBom.recording.RecordingResultService.TranscriptFinalizedEvent;
import com.ssafy.MalhaeBom.report.repository.FinalReportRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class EvaluationTriggerListenerTests {
  private final DebateTranscriptRepository transcriptRepository =
      Mockito.mock(DebateTranscriptRepository.class);
  private final FinalReportRepository finalReportRepository =
      Mockito.mock(FinalReportRepository.class);
  private final EvaluationRequestPublisher publisher =
      Mockito.mock(EvaluationRequestPublisher.class);
  private final EvaluationTriggerListener listener = new EvaluationTriggerListener(
      transcriptRepository, finalReportRepository, publisher);

  @Test
  void publishesEvaluationOnlyAfterEveryTranscriptIsCompleted() {
    when(transcriptRepository.findDebateRoomIdByTranscriptId(31L))
        .thenReturn(Optional.of(7L));
    when(transcriptRepository.countByDebateRoomId(7L)).thenReturn(6L);
    when(transcriptRepository.countByDebateRoomIdAndStatus(
        7L, DebateTranscriptStatus.COMPLETED)).thenReturn(6L);
    when(finalReportRepository.existsById(7L)).thenReturn(false);

    listener.afterTranscriptFinalized(new TranscriptFinalizedEvent(31L));

    verify(publisher).publishEvaluation(7L);
  }

  @Test
  void doesNotPublishEvaluationWhileAnyTranscriptIsIncomplete() {
    when(transcriptRepository.findDebateRoomIdByTranscriptId(31L))
        .thenReturn(Optional.of(7L));
    when(transcriptRepository.countByDebateRoomId(7L)).thenReturn(6L);
    when(transcriptRepository.countByDebateRoomIdAndStatus(
        7L, DebateTranscriptStatus.COMPLETED)).thenReturn(5L);

    listener.afterTranscriptFinalized(new TranscriptFinalizedEvent(31L));

    verify(publisher, never()).publishEvaluation(7L);
  }

  @Test
  void publishesEvaluationWhenRemainingTranscriptsFailed() {
    when(transcriptRepository.findDebateRoomIdByTranscriptId(31L))
        .thenReturn(Optional.of(7L));
    when(transcriptRepository.countByDebateRoomId(7L)).thenReturn(6L);
    when(transcriptRepository.countByDebateRoomIdAndStatus(
        7L, DebateTranscriptStatus.COMPLETED)).thenReturn(4L);
    when(transcriptRepository.countByDebateRoomIdAndStatus(
        7L, DebateTranscriptStatus.FAILED)).thenReturn(2L);
    when(finalReportRepository.existsById(7L)).thenReturn(false);

    listener.afterTranscriptFinalized(new TranscriptFinalizedEvent(31L));

    verify(publisher).publishEvaluation(7L);
  }

  @Test
  void doesNotPublishEvaluationWhenEveryTranscriptFailed() {
    when(transcriptRepository.findDebateRoomIdByTranscriptId(31L))
        .thenReturn(Optional.of(7L));
    when(transcriptRepository.countByDebateRoomId(7L)).thenReturn(6L);
    when(transcriptRepository.countByDebateRoomIdAndStatus(
        7L, DebateTranscriptStatus.FAILED)).thenReturn(6L);

    listener.afterTranscriptFinalized(new TranscriptFinalizedEvent(31L));

    verify(publisher, never()).publishEvaluation(7L);
  }
}
