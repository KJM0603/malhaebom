package com.ssafy.MalhaeBom.evaluation;

import com.fasterxml.jackson.databind.JsonNode;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRepository;
import com.ssafy.MalhaeBom.evaluation.EvaluationAiContract.ExecutionResponse;
import com.ssafy.MalhaeBom.evaluation.EvaluationReportWriter.StoredEvaluation;
import com.ssafy.MalhaeBom.report.repository.FinalReportRepository;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class EvaluationExecutionService {

  private final DebateRoomRepository debateRoomRepository;
  private final FinalReportRepository finalReportRepository;
  private final EvaluationRequestFactory requestFactory;
  private final EvaluationAiClient aiClient;
  private final EvaluationReportWriter reportWriter;
  private final GrowthEvaluationRequestFactory growthRequestFactory;

  public EvaluationExecutionService(
      DebateRoomRepository debateRoomRepository,
      FinalReportRepository finalReportRepository,
      EvaluationRequestFactory requestFactory,
      EvaluationAiClient aiClient,
      EvaluationReportWriter reportWriter,
      GrowthEvaluationRequestFactory growthRequestFactory) {
    this.debateRoomRepository = debateRoomRepository;
    this.finalReportRepository = finalReportRepository;
    this.requestFactory = requestFactory;
    this.aiClient = aiClient;
    this.reportWriter = reportWriter;
    this.growthRequestFactory = growthRequestFactory;
  }

  public ExecutionResponse execute(Long debateRoomId) {
    if (!debateRoomRepository.existsByIdAndDeletedAtIsNull(debateRoomId)) {
      throw new BusinessException(ErrorCode.EVALUATION_ROOM_DELETED);
    }
    if (finalReportRepository.existsById(debateRoomId)) {
      throw new BusinessException(ErrorCode.EVALUATION_ALREADY_EXISTS);
    }

    JsonNode evaluationResult = aiClient.evaluate(requestFactory.create(debateRoomId));
    StoredEvaluation stored = reportWriter.save(debateRoomId, evaluationResult);

    List<Long> growthGeneratedUserIds = new ArrayList<>();
    for (Long userId : stored.userIds()) {
      JsonNode growthRequest = growthRequestFactory.create(userId);
      if (growthRequest == null) {
        continue;
      }
      JsonNode growthResult = aiClient.generateGrowth(growthRequest);
      if (reportWriter.saveGrowth(userId, growthResult)) {
        growthGeneratedUserIds.add(userId);
      }
    }
    return new ExecutionResponse(
        debateRoomId,
        stored.teamReportCount(),
        stored.userIds().size(),
        List.copyOf(growthGeneratedUserIds));
  }
}
