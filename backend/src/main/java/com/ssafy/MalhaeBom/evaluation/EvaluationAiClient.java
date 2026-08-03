package com.ssafy.MalhaeBom.evaluation;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.recording.RecorderProperties;
import java.time.Duration;
import java.time.Instant;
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

  public EvaluationAiClient(
      @Qualifier("evaluationRestClient") RestClient client,
      RecorderProperties properties,
      ObjectMapper objectMapper) {
    this.client = client;
    this.properties = properties;
    this.objectMapper = objectMapper;
  }

  public JsonNode evaluate(EvaluationAiContract.EvaluationRequest request) {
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

  public JsonNode generateGrowth(JsonNode request) {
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
