package com.ssafy.MalhaeBom.debate.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Enumerated;
import jakarta.persistence.EnumType;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "debate_transcript")
public class DebateTranscript {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "transcript_id")
  private Long id;

  @Column(name = "transcript_content", nullable = false, columnDefinition = "TEXT")
  private String transcriptContent;

  @Column(name = "spoken_at", nullable = false, columnDefinition = "TIMESTAMP(3)")
  private LocalDateTime spokenAt;

  @Column(name = "ended_at", nullable = false, columnDefinition = "TIMESTAMP(3)")
  private LocalDateTime endedAt;

  @Column(name = "created_at", nullable = false, columnDefinition = "TIMESTAMP(0)")
  @ColumnDefault("CURRENT_TIMESTAMP")
  private LocalDateTime createdAt;

  @Column(name = "debate_room_role_id", nullable = false)
  private Long debateRoomRoleId;

  @Enumerated(EnumType.STRING)
  // Nullable keeps existing rows readable while the external migration/backfill runs.
  @Column(name = "transcription_status", nullable = true, length = 32)
  private DebateTranscriptStatus status;

  @Column(name = "recording_id", length = 128)
  private String recordingId;

  @Column(name = "recording_failure_code", length = 64)
  private String failureCode;

  @Column(name = "recording_deadline")
  private LocalDateTime recordingDeadline;

  @Column(name = "transcription_attempt")
  private Integer transcriptionAttempt;
  @Column(name = "transcription_job_id", length = 128)
  private String transcriptionJobId;
  @Column(name = "transcription_language", length = 16)
  private String transcriptionLanguage;
  @Column(name = "transcription_model", length = 64)
  private String transcriptionModel;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(
      name = "debate_room_role_id",
      insertable = false,
      updatable = false,
      foreignKey = @ForeignKey(name = "fk_debate_transcript_role"))
  private DebateRoomRole debateRoomRole;

  public static DebateTranscript create(
      Long debateRoomRoleId, LocalDateTime spokenAt, LocalDateTime endedAt) {
    DebateTranscript transcript = new DebateTranscript();
    transcript.transcriptContent = "";
    transcript.spokenAt = spokenAt;
    transcript.endedAt = endedAt;
    transcript.createdAt = LocalDateTime.now();
    transcript.debateRoomRoleId = debateRoomRoleId;
    transcript.status = DebateTranscriptStatus.PENDING;
    return transcript;
  }

  public void assignRecording(String recordingId, LocalDateTime deadline) {
    if (this.recordingId != null && !this.recordingId.equals(recordingId)) {
      if (status != null && status != DebateTranscriptStatus.PENDING) {
        throw new IllegalStateException("recordingId is immutable after recording starts");
      }
      this.failureCode = null;
      this.transcriptionAttempt = null;
      this.transcriptionJobId = null;
      this.transcriptionLanguage = null;
      this.transcriptionModel = null;
    }
    this.recordingId = recordingId;
    this.recordingDeadline = deadline;
    if (status == null) status = DebateTranscriptStatus.PENDING;
  }

  public void assignRecording(String recordingId) {
    assignRecording(recordingId, this.recordingDeadline);
  }

  public void markRecording() {
    if (status == DebateTranscriptStatus.PENDING) {
      status = DebateTranscriptStatus.RECORDING;
    }
  }

  public void markProcessing() {
    if (!isTerminal()) status = DebateTranscriptStatus.TRANSCRIBING;
  }

  public void markCompleted(String content) {
    if (status == DebateTranscriptStatus.FAILED) return;
    updateTranscriptContent(content);
    status = DebateTranscriptStatus.COMPLETED;
    failureCode = null;
  }

  public void markFailed(String failureCode) {
    if (status == DebateTranscriptStatus.COMPLETED) return;
    this.failureCode = failureCode;
    status = DebateTranscriptStatus.FAILED;
  }

  public boolean hasSameResult(Integer attempt, String jobId, String status, String text,
      String failureCode, String language, String model) {
    return java.util.Objects.equals(transcriptionAttempt, attempt)
        && java.util.Objects.equals(transcriptionJobId, jobId)
        && java.util.Objects.equals(this.status == null ? null : this.status.name(), status)
        && java.util.Objects.equals(transcriptContent, text == null ? "" : text)
        && java.util.Objects.equals(this.failureCode, failureCode)
        && java.util.Objects.equals(transcriptionLanguage, language)
        && java.util.Objects.equals(transcriptionModel, model);
  }

  public void recordResult(int attempt, String jobId, String resultStatus, String text,
      String failureCode, String language, String model) {
    this.transcriptionAttempt = attempt;
    this.transcriptionJobId = jobId;
    this.transcriptionLanguage = language;
    this.transcriptionModel = model;
    if ("COMPLETED".equals(resultStatus)) markCompleted(text);
    else if ("FAILED".equals(resultStatus)) markFailed(failureCode);
    else if ("TRANSCRIBING".equals(resultStatus)) markProcessing();
  }

  private boolean isTerminal() {
    return status == DebateTranscriptStatus.COMPLETED || status == DebateTranscriptStatus.FAILED;
  }

  public void updateTranscriptContent(String content) {
    this.transcriptContent = content == null ? "" : content;
  }

  public void updateEndedAt(LocalDateTime endedAt) {
    this.endedAt = endedAt;
  }

  public void updateEndedAt(LocalDateTime endedAt, LocalDateTime recordingDeadline) {
    this.endedAt = endedAt;
    this.recordingDeadline = recordingDeadline;
  }

  public void extendRecordingDeadline(LocalDateTime deadline) {
    if (!isTerminal()) {
      this.recordingDeadline = deadline;
    }
  }

  public void extendRecordingDeadlineBy(long millis) {
    if (!isTerminal() && recordingDeadline != null && millis > 0) {
      this.recordingDeadline = recordingDeadline.plusNanos(millis * 1_000_000L);
    }
  }

  public void updateTiming(LocalDateTime spokenAt, LocalDateTime endedAt) {
    this.spokenAt = spokenAt;
    this.endedAt = endedAt;
  }

}
