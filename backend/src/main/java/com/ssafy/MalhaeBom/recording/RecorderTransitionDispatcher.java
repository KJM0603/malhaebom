package com.ssafy.MalhaeBom.recording;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import com.ssafy.MalhaeBom.debate.repository.DebateTranscriptRepository;

/** Serializes recorder transition notifications per room and retries transient delivery. */
@Component
@RequiredArgsConstructor
public class RecorderTransitionDispatcher {
  private final RecorderClient client;
  private final RecorderProperties properties;
  private final DebateTranscriptRepository transcriptRepository;
  private final ConcurrentMap<Long, Object> roomLocks = new ConcurrentHashMap<>();

  public boolean dispatch(Long roomId, String sessionId, long stateVersion, Instant effectiveAt,
      List<RecorderClient.Turn> activeTurns) {
    return dispatch(roomId, sessionId, stateVersion, effectiveAt, activeTurns, false);
  }

  public boolean dispatch(Long roomId, String sessionId, long stateVersion, Instant effectiveAt,
      List<RecorderClient.Turn> activeTurns, boolean finished) {
    Object roomLock = roomLocks.computeIfAbsent(roomId, ignored -> new Object());
    synchronized (roomLock) {
      try {
        RecorderClient.TransitionRequest request = new RecorderClient.TransitionRequest(
            "transition-" + sessionId + "-" + stateVersion,
            roomId, stateVersion, effectiveAt,
            activeTurns == null ? List.of() : activeTurns, finished);
        int transitionAttempts = Math.max(1, properties.transitionMaxRetries() + 1);
        for (int attempt = 0; attempt < transitionAttempts; attempt++) {
          try {
            RecorderClient.EventResponse response = client.transition(sessionId, request);
            if (isApplied(response)) return true;
          } catch (RuntimeException ignored) {
            // Retry the same event id so the worker can replay its prior response.
          }
        }
        List<com.ssafy.MalhaeBom.debate.domain.DebateTranscript> failedTranscripts =
            transcriptRepository.findAllByRecordingIdStartingWith(sessionId + ":").stream()
            .filter(t -> t.getStatus() == null
                || t.getStatus() == com.ssafy.MalhaeBom.debate.domain.DebateTranscriptStatus.PENDING
                || t.getStatus() == com.ssafy.MalhaeBom.debate.domain.DebateTranscriptStatus.RECORDING)
            .peek(t -> t.markFailed("RECORDER_DELIVERY_FAILED"))
            .toList();
        if (!failedTranscripts.isEmpty()) {
          transcriptRepository.saveAll(failedTranscripts);
        }
        RecorderClient.CancelRequest cancelRequest = new RecorderClient.CancelRequest(
            "cancel-" + sessionId + "-" + stateVersion,
            roomId, "RECORDER_DELIVERY_FAILED");
        int cancelAttempts = Math.max(1, properties.transitionMaxRetries() + 1);
        for (int attempt = 0; attempt < cancelAttempts; attempt++) {
          try {
            RecorderClient.EventResponse response =
                client.cancelAfterTransitionFailure(sessionId, cancelRequest);
            if (isApplied(response)) break;
          } catch (RuntimeException ignored) {
            // Keep this recovery inside the transition timeout budget as well.
          }
        }
        return false;
      } finally {
        if (finished) {
          roomLocks.remove(roomId, roomLock);
        }
      }
    }
  }

  public boolean pause(Long roomId, String sessionId, long stateVersion, Instant effectiveAt) {
    return dispatchControl(roomId, sessionId, stateVersion, effectiveAt, true);
  }

  public boolean resume(Long roomId, String sessionId, long stateVersion, Instant effectiveAt) {
    return dispatchControl(roomId, sessionId, stateVersion, effectiveAt, false);
  }

  private boolean dispatchControl(Long roomId, String sessionId, long stateVersion,
      Instant effectiveAt, boolean pause) {
    if (sessionId == null || sessionId.isBlank()) {
      return true;
    }
    Object roomLock = roomLocks.computeIfAbsent(roomId, ignored -> new Object());
    synchronized (roomLock) {
      RecorderClient.ControlRequest request = new RecorderClient.ControlRequest(
          (pause ? "pause-" : "resume-") + sessionId + "-" + stateVersion,
          roomId, stateVersion, effectiveAt);
      int attempts = Math.max(1, properties.transitionMaxRetries() + 1);
      for (int attempt = 0; attempt < attempts; attempt++) {
        try {
          RecorderClient.EventResponse response = pause
              ? client.pause(sessionId, request)
              : client.resume(sessionId, request);
          if (isApplied(response)) {
            return true;
          }
        } catch (RuntimeException ignored) {
          // Retry the same event id so the worker can replay its prior response.
        }
      }
      return false;
    }
  }

  private boolean isApplied(RecorderClient.EventResponse response) {
    if (response == null || response.status() == null) {
      return false;
    }
    return switch (response.status().toUpperCase(java.util.Locale.ROOT)) {
      case "ACCEPTED", "APPLIED", "PAUSED", "RECORDING", "ARMED", "STOPPED" -> true;
      default -> false;
    };
  }
}
