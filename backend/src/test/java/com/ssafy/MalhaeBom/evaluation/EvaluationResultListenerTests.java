package com.ssafy.MalhaeBom.evaluation;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRepository;
import com.ssafy.MalhaeBom.evaluation.EvaluationMessages.EvaluationResultMessage;
import com.ssafy.MalhaeBom.evaluation.EvaluationMessages.GrowthResultMessage;
import com.ssafy.MalhaeBom.evaluation.EvaluationReportWriter.StoredEvaluation;
import com.ssafy.MalhaeBom.report.repository.FinalReportRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class EvaluationResultListenerTests {
  private final ObjectMapper objectMapper = new ObjectMapper();
  private final DebateRoomRepository debateRoomRepository = mock(DebateRoomRepository.class);
  private final FinalReportRepository finalReportRepository = mock(FinalReportRepository.class);
  private final EvaluationReportWriter reportWriter = mock(EvaluationReportWriter.class);
  private final EvaluationRequestPublisher publisher = mock(EvaluationRequestPublisher.class);
  private final EvaluationResultListener listener = new EvaluationResultListener(
      debateRoomRepository, finalReportRepository, reportWriter, publisher,
      new SimpleMeterRegistry());

  @Test
  void storesCompletedResultAndPublishesGrowthRequests() throws Exception {
    JsonNode result = objectMapper.readTree("{\"debate_room_id\":7}");
    when(debateRoomRepository.existsByIdAndDeletedAtIsNull(7L)).thenReturn(true);
    when(finalReportRepository.existsById(7L)).thenReturn(false);
    when(reportWriter.save(7L, result))
        .thenReturn(new StoredEvaluation(7L, 2, List.of(101L, 102L)));

    listener.onEvaluationResult(new EvaluationResultMessage(
        7L, Instant.now(), "COMPLETED", null, result));

    verify(reportWriter).save(7L, result);
    verify(publisher).publishGrowth(101L);
    verify(publisher).publishGrowth(102L);
  }

  @Test
  void skipsRedeliveredResultWhenReportAlreadyExists() throws Exception {
    when(debateRoomRepository.existsByIdAndDeletedAtIsNull(7L)).thenReturn(true);
    when(finalReportRepository.existsById(7L)).thenReturn(true);

    listener.onEvaluationResult(new EvaluationResultMessage(
        7L, Instant.now(), "COMPLETED", null, objectMapper.readTree("{}")));

    verify(reportWriter, never()).save(any(), any());
    verify(publisher, never()).publishGrowth(any());
  }

  @Test
  void skipsResultWhenRoomWasDeletedWhileQueued() throws Exception {
    when(debateRoomRepository.existsByIdAndDeletedAtIsNull(7L)).thenReturn(false);

    listener.onEvaluationResult(new EvaluationResultMessage(
        7L, Instant.now(), "COMPLETED", null, objectMapper.readTree("{}")));

    verify(reportWriter, never()).save(any(), any());
  }

  @Test
  void recordsFailureWithoutSavingWhenAiReportsFailure() {
    listener.onEvaluationResult(new EvaluationResultMessage(
        7L, Instant.now(), "FAILED", "EVALUATION_RETRY_EXHAUSTED", null));

    verify(reportWriter, never()).save(any(), any());
    verify(publisher, never()).publishGrowth(any());
  }

  @Test
  void storesCompletedGrowthResult() throws Exception {
    JsonNode result = objectMapper.readTree("{\"status\":\"ready\"}");
    when(reportWriter.saveGrowth(101L, result)).thenReturn(true);

    listener.onGrowthResult(new GrowthResultMessage(
        101L, Instant.now(), "COMPLETED", null, result));

    verify(reportWriter).saveGrowth(101L, result);
  }

  @Test
  void doesNotStoreFailedGrowthResult() {
    listener.onGrowthResult(new GrowthResultMessage(
        101L, Instant.now(), "FAILED", "EVALUATION_RETRY_EXHAUSTED", null));

    verify(reportWriter, never()).saveGrowth(any(), any());
  }
}
