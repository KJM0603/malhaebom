package com.ssafy.MalhaeBom.recording;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class RecorderClient {
  private final RestClient client;
  private final RestClient transitionClient;
  private final RecorderProperties properties;
  private final MeterRegistry meterRegistry;

  public RecorderClient(
      @Qualifier("recorderRestClient") RestClient client,
      @Qualifier("recorderTransitionRestClient") RestClient transitionClient,
      RecorderProperties properties,
      MeterRegistry meterRegistry) {
    this.client = client;
    this.transitionClient = transitionClient;
    this.properties = properties;
    this.meterRegistry = meterRegistry;
  }

  public PrepareResponse prepare(PrepareRequest request) {
    return timed("prepare", () -> client.post()
        .uri("/internal/ai/v1/recording-sessions/prepare")
        .header("X-Recorder-Token", requiredToken())
        .contentType(MediaType.APPLICATION_JSON).body(request).retrieve().body(PrepareResponse.class));
  }

  public EventResponse activate(String sessionId, ActivateRequest request) {
    return timed("activate", () -> client.post()
        .uri("/internal/ai/v1/recording-sessions/{sessionId}/activate", sessionId)
        .header("X-Recorder-Token", requiredToken()).contentType(MediaType.APPLICATION_JSON)
        .body(request).retrieve().body(EventResponse.class));
  }

  public EventResponse transition(String sessionId, TransitionRequest request) {
    return timed("transition", () -> transitionClient.post()
        .uri("/internal/ai/v1/recording-sessions/{sessionId}/transition", sessionId)
        .header("X-Recorder-Token", requiredToken()).contentType(MediaType.APPLICATION_JSON)
        .body(request).retrieve().body(EventResponse.class));
  }

  public EventResponse pause(String sessionId, ControlRequest request) {
    return timed("pause", () -> transitionClient.post()
        .uri("/internal/ai/v1/recording-sessions/{sessionId}/pause", sessionId)
        .header("X-Recorder-Token", requiredToken()).contentType(MediaType.APPLICATION_JSON)
        .body(request).retrieve().body(EventResponse.class));
  }

  public EventResponse resume(String sessionId, ControlRequest request) {
    return timed("resume", () -> transitionClient.post()
        .uri("/internal/ai/v1/recording-sessions/{sessionId}/resume", sessionId)
        .header("X-Recorder-Token", requiredToken()).contentType(MediaType.APPLICATION_JSON)
        .body(request).retrieve().body(EventResponse.class));
  }

  public EventResponse cancel(String sessionId, CancelRequest request) {
    return timed("cancel", () -> client.post()
        .uri("/internal/ai/v1/recording-sessions/{sessionId}/cancel", sessionId)
        .header("X-Recorder-Token", requiredToken()).contentType(MediaType.APPLICATION_JSON)
        .body(request).retrieve().body(EventResponse.class));
  }

  public EventResponse cancelWithTransitionTimeout(String sessionId, CancelRequest request) {
    return timed("cancel", () -> transitionClient.post()
        .uri("/internal/ai/v1/recording-sessions/{sessionId}/cancel", sessionId)
        .header("X-Recorder-Token", requiredToken()).contentType(MediaType.APPLICATION_JSON)
        .body(request).retrieve().body(EventResponse.class));
  }

  private <T> T timed(String operation, Supplier<T> call) {
    Timer.Sample sample = Timer.start(meterRegistry);
    String outcome = "failure";
    try {
      T result = call.get();
      outcome = "success";
      return result;
    } finally {
      sample.stop(Timer.builder("ai.recorder.call")
          .description("Backend가 AI recorder API 호출을 끝낼 때까지 걸린 시간")
          .tag("operation", operation)
          .tag("outcome", outcome)
          .register(meterRegistry));
    }
  }

  public EventResponse cancelAfterTransitionFailure(String sessionId, CancelRequest request) {
    return cancelWithTransitionTimeout(sessionId, request);
  }

  private String requiredToken() {
    if (properties.backendCallbackToken() == null || properties.backendCallbackToken().isBlank()) {
      throw new IllegalStateException("RECORDER_BE_TO_AI_TOKEN is not configured");
    }
    return properties.backendCallbackToken();
  }

  public record PrepareRequest(String eventId, String sessionId, Long debateRoomId,
      String roomName, String livekitToken, List<String> expectedParticipantIdentities,
      Instant backendSentAt) {}
  public record ActivateRequest(String eventId, Long debateRoomId, String topic, String format,
      long baselineStateVersion, long armedStateVersion, Instant initialEffectiveAt,
      List<Turn> turns) {}
  public record TransitionRequest(String eventId, Long debateRoomId, long stateVersion,
      Instant effectiveAt, List<Turn> activeTurns, boolean finished) {}
  public record ControlRequest(String eventId, Long debateRoomId, long stateVersion,
      Instant effectiveAt) {}
  public record CancelRequest(String eventId, Long debateRoomId, String reason) {}
  public record Turn(Long transcriptId, Long userId, String participantIdentity,
      int stageOrder, String recordingId, String team, String role) {}
  public record PrepareResponse(String status, String eventId,
      int expectedCount, int subscribedPumpCount,
      Instant workerReceivedAt, Instant workerSentAt) {}
  public record EventResponse(String status, String eventId, String manifestHash) {}

  public static String eventId() { return UUID.randomUUID().toString(); }
}
