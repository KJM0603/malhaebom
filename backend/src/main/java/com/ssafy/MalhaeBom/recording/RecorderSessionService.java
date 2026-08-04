package com.ssafy.MalhaeBom.recording;

import com.ssafy.MalhaeBom.livekit.LiveKitTokenService;
import java.time.Instant;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class RecorderSessionService {
  private final RecorderClient client;
  private final LiveKitTokenService tokenService;
  private final RecorderProperties properties;

  public void prepare(Long debateRoomId, String sessionId, List<Long> userIds) {
    List<String> identities = userIds.stream().filter(Objects::nonNull)
        .map(tokenService::identity).distinct().toList();
    if (identities.size() != userIds.stream().filter(Objects::nonNull).distinct().count()) {
      throw new IllegalArgumentException("duplicate recorder participant identity");
    }
    String recorderIdentity = "recorder-" + debateRoomId + "-" + sessionId;
    String eventId = RecorderClient.eventId();
    Instant backendSentAt = Instant.now();
    RecorderClient.PrepareResponse response = client.prepare(new RecorderClient.PrepareRequest(eventId, sessionId,
        debateRoomId, tokenService.roomName(debateRoomId),
        tokenService.createRecorderJoinToken(debateRoomId, recorderIdentity), identities,
        backendSentAt));
    Instant backendReceivedAt = Instant.now();
    if (response == null || !"READY".equalsIgnoreCase(response.status())
        || !eventId.equals(response.eventId())
        || response.expectedCount() != identities.size()
        || response.subscribedPumpCount() != identities.size()
        || !clockAligned(backendSentAt, backendReceivedAt,
            response.workerReceivedAt(), response.workerSentAt())) {
      throw new IllegalStateException("recorder is not ready");
    }
  }

  public void activate(Long debateRoomId, String sessionId, String topic, String format,
      long baselineVersion, long armedVersion, List<RecorderClient.Turn> turns) {
    String eventId = RecorderClient.eventId();
    RecorderClient.EventResponse response = client.activate(sessionId,
        new RecorderClient.ActivateRequest(eventId, debateRoomId, topic, format,
            baselineVersion, armedVersion, Instant.now(), turns));
    if (response == null || !("ARMED".equalsIgnoreCase(response.status())
        || "ACCEPTED".equalsIgnoreCase(response.status()))
        || !eventId.equals(response.eventId())
        || !manifestHash(turns).equalsIgnoreCase(response.manifestHash())) {
      throw new IllegalStateException("recorder manifest was not armed");
    }
  }

  public void cancel(Long debateRoomId, String sessionId, String reason) {
    RecorderClient.CancelRequest request = new RecorderClient.CancelRequest(
        RecorderClient.eventId(), debateRoomId, reason);
    RuntimeException lastFailure = null;
    int attempts = Math.max(1, properties.transitionMaxRetries() + 1);
    for (int attempt = 0; attempt < attempts; attempt++) {
      try {
        RecorderClient.EventResponse response =
            client.cancelWithTransitionTimeout(sessionId, request);
        if (response != null && response.status() != null
            && ("CANCELLED".equalsIgnoreCase(response.status())
            || "ACCEPTED".equalsIgnoreCase(response.status())
            || "STOPPED".equalsIgnoreCase(response.status()))) {
          return;
        }
        lastFailure = new IllegalStateException("recorder cancellation was not accepted");
      } catch (RuntimeException exception) {
        lastFailure = exception;
      }
    }
    throw new IllegalStateException("recorder cancellation failed", lastFailure);
  }

  public static String recordingId(String sessionId, Long transcriptId) {
    return sessionId + ":" + transcriptId + ":1";
  }

  static String manifestHash(List<RecorderClient.Turn> turns) {
    String canonical = turns.stream()
        .map(turn -> String.join("\u001f",
            String.valueOf(turn.transcriptId()),
            turn.recordingId(),
            String.valueOf(turn.userId()),
            turn.participantIdentity(),
            String.valueOf(turn.stageOrder()),
            turn.team(),
            turn.role()))
        .collect(Collectors.joining("\u001e"));
    try {
      return HexFormat.of().formatHex(
          MessageDigest.getInstance("SHA-256")
              .digest(canonical.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException exception) {
      throw new IllegalStateException("SHA-256 is unavailable", exception);
    }
  }

  private boolean clockAligned(
      Instant backendSentAt,
      Instant backendReceivedAt,
      Instant workerReceivedAt,
      Instant workerSentAt) {
    if (workerReceivedAt == null || workerSentAt == null
        || workerSentAt.isBefore(workerReceivedAt)
        || backendReceivedAt.isBefore(backendSentAt)) {
      return false;
    }
    long roundTripMillis = backendReceivedAt.toEpochMilli() - backendSentAt.toEpochMilli();
    long workerProcessingMillis = workerSentAt.toEpochMilli() - workerReceivedAt.toEpochMilli();
    if (workerProcessingMillis > roundTripMillis) {
      return false;
    }
    long offsetMillis = ((workerReceivedAt.toEpochMilli() - backendSentAt.toEpochMilli())
        + (workerSentAt.toEpochMilli() - backendReceivedAt.toEpochMilli())) / 2;
    return Math.abs(offsetMillis) <= properties.maxClockSkewMillis();
  }
}
