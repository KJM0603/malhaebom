package com.ssafy.MalhaeBom.report.domain;

import com.ssafy.MalhaeBom.debate.domain.DebateTranscript;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "transcript_ai_report")
public class TranscriptAiReport {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "transcript_report_id")
  private Long id;

  @Column(name = "quoted_text", nullable = false, columnDefinition = "TEXT")
  private String quotedText;

  @Column(name = "observation", nullable = false, columnDefinition = "TEXT")
  private String observation;

  @Column(name = "improvement", nullable = false, columnDefinition = "TEXT")
  private String improvement;

  @Column(name = "suggested_phrase", columnDefinition = "TEXT")
  private String suggestedPhrase;

  @Column(name = "created_at", nullable = false, columnDefinition = "TIMESTAMP(0)")
  @ColumnDefault("CURRENT_TIMESTAMP")
  private LocalDateTime createdAt;

  @Column(name = "transcript_id", nullable = false)
  private Long transcriptId;

  @Column(name = "report_criterion_id", nullable = false)
  private Long reportCriterionId;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(
      name = "transcript_id",
      insertable = false,
      updatable = false,
      foreignKey = @ForeignKey(name = "fk_transcript_ai_report_transcript"))
  private DebateTranscript transcript;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(
      name = "report_criterion_id",
      insertable = false,
      updatable = false,
      foreignKey = @ForeignKey(name = "fk_transcript_ai_report_criterion"))
  private AiReportCriterion reportCriterion;

  public static TranscriptAiReport create(
      Long transcriptId,
      Long reportCriterionId,
      String quotedText,
      String observation,
      String improvement,
      String suggestedPhrase) {
    TranscriptAiReport report = new TranscriptAiReport();
    report.transcriptId = transcriptId;
    report.reportCriterionId = reportCriterionId;
    report.quotedText = quotedText;
    report.observation = observation;
    report.improvement = improvement;
    report.suggestedPhrase = suggestedPhrase;
    report.createdAt = LocalDateTime.now();
    return report;
  }
}
