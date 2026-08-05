package com.ssafy.MalhaeBom.evaluation;

import com.fasterxml.jackson.databind.JsonNode;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRepository;
import com.ssafy.MalhaeBom.evaluation.EvaluationMessages.EvaluationRequestMessage;
import com.ssafy.MalhaeBom.evaluation.EvaluationMessages.GrowthRequestMessage;
import com.ssafy.MalhaeBom.report.repository.FinalReportRepository;
import java.time.Instant;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

/** 평가·성장 리포트 요청을 durable queue로 발행한다. 실제 생성은 AI consumer가 수행한다. */
@Service
public class EvaluationRequestPublisher {

  private final DebateRoomRepository debateRoomRepository;
  private final FinalReportRepository finalReportRepository;
  private final EvaluationRequestFactory requestFactory;
  private final GrowthEvaluationRequestFactory growthRequestFactory;
  private final RabbitTemplate rabbitTemplate;

  public EvaluationRequestPublisher(
      DebateRoomRepository debateRoomRepository,
      FinalReportRepository finalReportRepository,
      EvaluationRequestFactory requestFactory,
      GrowthEvaluationRequestFactory growthRequestFactory,
      RabbitTemplate rabbitTemplate) {
    this.debateRoomRepository = debateRoomRepository;
    this.finalReportRepository = finalReportRepository;
    this.requestFactory = requestFactory;
    this.growthRequestFactory = growthRequestFactory;
    this.rabbitTemplate = rabbitTemplate;
  }

  public void publishEvaluation(Long debateRoomId) {
    if (!debateRoomRepository.existsByIdAndDeletedAtIsNull(debateRoomId)) {
      throw new BusinessException(ErrorCode.EVALUATION_ROOM_DELETED);
    }
    if (finalReportRepository.existsById(debateRoomId)) {
      throw new BusinessException(ErrorCode.EVALUATION_ALREADY_EXISTS);
    }
    EvaluationAiContract.EvaluationRequest payload = requestFactory.create(debateRoomId);
    rabbitTemplate.convertAndSend(
        EvaluationMessages.EXCHANGE,
        EvaluationMessages.EVALUATION_REQUEST_ROUTING_KEY,
        new EvaluationRequestMessage(debateRoomId, Instant.now(), payload));
  }

  /**
   * 개인 리포트가 충분히 쌓인 사용자만 성장 리포트 요청을 발행한다.
   *
   * @return 발행 여부
   */
  public boolean publishGrowth(Long userId) {
    JsonNode payload = growthRequestFactory.create(userId);
    if (payload == null) {
      return false;
    }
    rabbitTemplate.convertAndSend(
        EvaluationMessages.EXCHANGE,
        EvaluationMessages.GROWTH_REQUEST_ROUTING_KEY,
        new GrowthRequestMessage(userId, Instant.now(), payload));
    return true;
  }
}
