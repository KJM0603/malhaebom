package com.ssafy.MalhaeBom.evaluation;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.recording.RecorderProperties;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.time.Instant;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class EvaluationAiClient {

  private static final Duration POLL_INTERVAL = Duration.ofMillis(250);

  private final RestClient client;
  private final RecorderProperties properties;
  private final ObjectMapper objectMapper;
  private final MeterRegistry meterRegistry;

  public EvaluationAiClient(
      @Qualifier("evaluationRestClient") RestClient client,
      RecorderProperties properties,
      ObjectMapper objectMapper,
      MeterRegistry meterRegistry) {
    this.client = client;
    this.properties = properties;
    this.objectMapper = objectMapper;
    this.meterRegistry = meterRegistry;
  }

  public JsonNode evaluate(EvaluationAiContract.EvaluationRequest request) {
    return timed("evaluate", () -> doEvaluate(request));
  }

  public JsonNode generateGrowth(JsonNode request) {
    return timed("growth", () -> doGenerateGrowth(request));
  }

  /** AI 평가 호출의 소요 시간을 job polling 대기까지 포함해 operation·outcome별로 기록한다. */
  private <T> T timed(String operation, Supplier<T> call) {
    Timer.Sample sample = Timer.start(meterRegistry);
    String outcome = "failure";
    try {
      T result = call.get();
      outcome = "success";
      return result;
    } finally {
      sample.stop(Timer.builder("ai.evaluation.call")
          .description("Backend가 AI 평가 API 호출을 끝낼 때까지 걸린 시간")
          .tag("operation", operation)
          .tag("outcome", outcome)
          .register(meterRegistry));
    }
  }

  private JsonNode doEvaluate(EvaluationAiContract.EvaluationRequest request) {
    try {
      JsonNode accepted = parse(client.post()
          .uri("/internal/ai/v1/evaluations")
          .header("X-Recorder-Token", requiredToken())
          .contentType(MediaType.APPLICATION_JSON)
          .body(json(request))
          .retrieve()
          .body(String.class));
      String jobId = required(accepted, "data", "jobId").asText();
      Instant deadline = Instant.now().plusSeconds(properties.resultTimeoutSeconds());
      while (Instant.now().isBefore(deadline)) {
        JsonNode jobEnvelope = parse(client.get()
            .uri("/internal/ai/v1/jobs/{jobId}", jobId)
            .header("X-Recorder-Token", requiredToken())
            .retrieve()
            .body(String.class));
        JsonNode job = required(jobEnvelope, "data");
        String status = required(job, "status").asText();
        if ("COMPLETED".equals(status)) {
          return required(job, "result");
        }
        if ("FAILED".equals(status)) {
          throw new BusinessException(ErrorCode.AI_EVALUATION_FAILED);
        }
        pause();
      }
      throw new BusinessException(ErrorCode.AI_EVALUATION_FAILED);
    } catch (RestClientException exception) {
      throw new BusinessException(ErrorCode.AI_EVALUATION_FAILED);
    }
  }

  private JsonNode doGenerateGrowth(JsonNode request) {
    try {
      JsonNode envelope = parse(client.post()
          .uri("/internal/ai/v1/growth-evaluations")
          .header("X-Recorder-Token", requiredToken())
          .contentType(MediaType.APPLICATION_JSON)
          .body(json(request))
          .retrieve()
          .body(String.class));
      return required(envelope, "data");
    } catch (RestClientException exception) {
      throw new BusinessException(ErrorCode.AI_EVALUATION_FAILED);
    }
  }

  private JsonNode required(JsonNode node, String... path) {
    JsonNode current = node;
    for (String part : path) {
      if (current == null || current.isNull() || !current.has(part)) {
        throw new BusinessException(ErrorCode.AI_EVALUATION_FAILED);
      }
      current = current.get(part);
    }
    if (current == null || current.isNull() || current.isMissingNode()) {
      throw new BusinessException(ErrorCode.AI_EVALUATION_FAILED);
    }
    return current;
  }

  private String requiredToken() {
    if (properties.backendCallbackToken() == null
        || properties.backendCallbackToken().isBlank()) {
      throw new IllegalStateException("RECORDER_BE_TO_AI_TOKEN is not configured");
    }
    return properties.backendCallbackToken();
  }

  private String json(Object value) {
    try {
      return objectMapper.writeValueAsString(value);
    } catch (JsonProcessingException exception) {
      throw new BusinessException(ErrorCode.AI_EVALUATION_FAILED);
    }
  }

  private JsonNode parse(String value) {
    if (value == null || value.isBlank()) {
      throw new BusinessException(ErrorCode.AI_EVALUATION_FAILED);
    }
    try {
      return objectMapper.readTree(value);
    } catch (JsonProcessingException exception) {
      throw new BusinessException(ErrorCode.AI_EVALUATION_FAILED);
    }
  }

  private void pause() {
    try {
      Thread.sleep(POLL_INTERVAL.toMillis());
    } catch (InterruptedException exception) {
      Thread.currentThread().interrupt();
      throw new BusinessException(ErrorCode.AI_EVALUATION_FAILED);
    }
  }
}
