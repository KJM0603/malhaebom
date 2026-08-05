package com.ssafy.MalhaeBom.recording;

import com.ssafy.MalhaeBom.debate.domain.DebateTranscript;
import com.ssafy.MalhaeBom.debate.repository.DebateTranscriptRepository;
import com.ssafy.MalhaeBom.common.exception.RecordingCallbackConflictException;
import com.ssafy.MalhaeBom.common.exception.RecordingTerminalImmutableException;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import java.time.Duration;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class RecordingResultService {
  private final DebateTranscriptRepository transcriptRepository;
  private final RecorderProperties properties;
  private final ApplicationEventPublisher eventPublisher;
  private final MeterRegistry meterRegistry;

  @Transactional
  public Result apply(Result result) {
    if (result.transcriptId() == null || result.recordingId() == null
        || result.recordingId().isBlank() || result.attempt() < 1
        || result.jobId() == null || result.jobId().isBlank()
        || result.status() == null || result.status().isBlank()) {
      throw new IllegalArgumentException("invalid recorder callback");
    }
    DebateTranscript transcript = transcriptRepository.findByIdForUpdate(result.transcriptId())
        .orElseThrow(() -> new IllegalArgumentException("unknown transcriptId"));
    if (transcript.getRecordingId() == null || !transcript.getRecordingId().equals(result.recordingId())) {
      throw new RecordingCallbackConflictException();
    }
    String currentStatus = transcript.getStatus() == null ? "PENDING" : transcript.getStatus().name();
    if (currentStatus.equals(result.status())) {
      if (transcript.hasSameResult(result.attempt(), result.jobId(), result.status(), result.text(),
          result.failureCode(), result.language(), result.model())) return result;
      throw new RecordingCallbackConflictException();
    }
    if (currentStatus.equals("COMPLETED") || currentStatus.equals("FAILED")) {
      throw new RecordingTerminalImmutableException();
    }
    if (transcript.getTranscriptionAttempt() != null
        && (result.attempt() < transcript.getTranscriptionAttempt()
        || (result.attempt() == transcript.getTranscriptionAttempt()
        && !java.util.Objects.equals(result.jobId(), transcript.getTranscriptionJobId())))) {
      throw new RecordingCallbackConflictException();
    }
    if (!result.status().equals("TRANSCRIBING") && !result.status().equals("COMPLETED")
        && !result.status().equals("FAILED")) {
      throw new IllegalArgumentException("unsupported recorder callback status");
    }
    if (result.status().equals("TRANSCRIBING")) {
      transcript.extendRecordingDeadline(
          LocalDateTime.now().plusSeconds(properties.resultTimeoutSeconds()));
    }
    transcript.recordResult(result.attempt(), result.jobId(), result.status(), result.text(),
        result.failureCode(), result.language(), result.model());
    if (result.status().equals("COMPLETED") || result.status().equals("FAILED")) {
      recordTurnaround(transcript, result.status(), result.failureCode());
      eventPublisher.publishEvent(
          new TranscriptFinalizedEvent(transcript.getId()));
    }
    return result;
  }

  /** 발언 종료 시각부터 terminal callback 수락까지 걸린 시간을 기록한다. */
  private void recordTurnaround(DebateTranscript transcript, String status, String failureCode) {
    if (transcript.getEndedAt() == null) {
      return;
    }
    Duration elapsed = Duration.between(transcript.getEndedAt(), LocalDateTime.now());
    if (elapsed.isNegative()) {
      return;
    }
    Timer.builder("stt.turnaround")
        .description("발언 종료부터 STT terminal callback 수락까지 걸린 시간")
        .tag("status", status)
        .tag("failureCode", failureCode == null ? "none" : failureCode)
        .register(meterRegistry)
        .record(elapsed);
  }

  /** 전사가 종결 상태(COMPLETED 또는 FAILED)에 도달했음을 알린다. */
  public record TranscriptFinalizedEvent(Long transcriptId) {}

  public record Result(Long transcriptId, String recordingId, int attempt, String jobId,
      String status, String text, String failureCode, String language, String model) {}
}
