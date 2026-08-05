package com.ssafy.MalhaeBom.evaluation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRepository;
import com.ssafy.MalhaeBom.evaluation.EvaluationAiContract.EvaluationRequest;
import com.ssafy.MalhaeBom.evaluation.EvaluationAiContract.ExecutionResponse;
import com.ssafy.MalhaeBom.evaluation.EvaluationReportWriter.StoredEvaluation;
import com.ssafy.MalhaeBom.report.repository.FinalReportRepository;
import java.util.List;
import org.junit.jupiter.api.Test;

class EvaluationExecutionServiceTests {
  private final DebateRoomRepository debateRoomRepository = mock(DebateRoomRepository.class);
  private final FinalReportRepository finalReportRepository = mock(FinalReportRepository.class);
  private final EvaluationRequestFactory requestFactory = mock(EvaluationRequestFactory.class);
  private final EvaluationAiClient aiClient = mock(EvaluationAiClient.class);
  private final EvaluationReportWriter reportWriter = mock(EvaluationReportWriter.class);
  private final GrowthEvaluationRequestFactory growthRequestFactory =
      mock(GrowthEvaluationRequestFactory.class);
  private final EvaluationExecutionService service = new EvaluationExecutionService(
      debateRoomRepository,
      finalReportRepository,
      requestFactory,
      aiClient,
      reportWriter,
      growthRequestFactory);

  @Test
  void evaluatesStoresAndThenGeneratesEligibleGrowthReport() throws Exception {
    ObjectMapper mapper = new ObjectMapper();
    EvaluationRequest request = new EvaluationRequest(7L, "주제", "CEDA", List.of());
    JsonNode evaluationResult = mapper.readTree("{\"debate_room_id\":7}");
    JsonNode growthRequest = mapper.readTree("{\"user_id\":101}");
    JsonNode growthResult = mapper.readTree("{\"status\":\"ready\"}");
    when(debateRoomRepository.existsByIdAndDeletedAtIsNull(7L)).thenReturn(true);
    when(finalReportRepository.existsById(7L)).thenReturn(false);
    when(requestFactory.create(7L)).thenReturn(request);
    when(aiClient.evaluate(request)).thenReturn(evaluationResult);
    when(reportWriter.save(7L, evaluationResult))
        .thenReturn(new StoredEvaluation(7L, 2, List.of(101L, 102L)));
    when(growthRequestFactory.create(101L)).thenReturn(growthRequest);
    when(growthRequestFactory.create(102L)).thenReturn(null);
    when(aiClient.generateGrowth(growthRequest)).thenReturn(growthResult);
    when(reportWriter.saveGrowth(101L, growthResult)).thenReturn(true);

    ExecutionResponse response = service.execute(7L);

    assertThat(response.teamReportCount()).isEqualTo(2);
    assertThat(response.individualReportCount()).isEqualTo(2);
    assertThat(response.growthGeneratedUserIds()).containsExactly(101L);
    verify(reportWriter).save(7L, evaluationResult);
    verify(reportWriter).saveGrowth(101L, growthResult);
  }

  @Test
  void skipsEvaluationWhenDebateRoomWasDeleted() {
    when(debateRoomRepository.existsByIdAndDeletedAtIsNull(7L)).thenReturn(false);

    assertThatThrownBy(() -> service.execute(7L))
        .isInstanceOfSatisfying(
            BusinessException.class,
            exception -> assertThat(exception.errorCode())
                .isEqualTo(ErrorCode.EVALUATION_ROOM_DELETED));
    verify(aiClient, never()).evaluate(any());
  }
}
