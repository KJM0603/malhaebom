package com.ssafy.MalhaeBom.evaluation;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;

/**
 * Backend와 AI가 RabbitMQ로 주고받는 평가·성장 메시지 계약.
 * 큐·routing key 이름은 AI의 app/mq/consumer.py와 항상 같아야 한다.
 */
public final class EvaluationMessages {

  private EvaluationMessages() {}

  public static final String EXCHANGE = "malhaebom.evaluation";
  public static final String DEAD_LETTER_EXCHANGE = "malhaebom.evaluation.dlx";

  public static final String EVALUATION_REQUEST_QUEUE = "evaluation.request.q";
  public static final String EVALUATION_REQUEST_ROUTING_KEY = "evaluation.request";
  public static final String EVALUATION_RESULT_QUEUE = "evaluation.result.q";
  public static final String EVALUATION_RESULT_ROUTING_KEY = "evaluation.result";
  public static final String GROWTH_REQUEST_QUEUE = "growth.request.q";
  public static final String GROWTH_REQUEST_ROUTING_KEY = "growth.request";
  public static final String GROWTH_RESULT_QUEUE = "growth.result.q";
  public static final String GROWTH_RESULT_ROUTING_KEY = "growth.result";

  public static final String STATUS_COMPLETED = "COMPLETED";

  /** payload는 기존 HTTP POST /evaluations 본문과 동일한 형태를 유지한다. */
  public record EvaluationRequestMessage(
      Long debateRoomId,
      Instant requestedAt,
      EvaluationAiContract.EvaluationRequest payload) {}

  public record EvaluationResultMessage(
      Long debateRoomId,
      Instant requestedAt,
      String status,
      String failureCode,
      JsonNode result) {}

  /** payload는 기존 HTTP POST /growth-evaluations 본문과 동일한 형태를 유지한다. */
  public record GrowthRequestMessage(
      Long userId,
      Instant requestedAt,
      JsonNode payload) {}

  public record GrowthResultMessage(
      Long userId,
      Instant requestedAt,
      String status,
      String failureCode,
      JsonNode result) {}
}
