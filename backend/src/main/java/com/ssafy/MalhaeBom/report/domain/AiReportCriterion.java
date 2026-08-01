package com.ssafy.MalhaeBom.report.domain;

import jakarta.persistence.Column;
import jakarta.persistence.CheckConstraint;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(
    name = "ai_report_criterion",
    check =
        @CheckConstraint(
            name = "ck_ai_report_criterion_speech_score",
            constraint = "speech_score IN ('잘함', '부분수행', '개선필요', '판단불가')"))
public class AiReportCriterion {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "report_criterion_id")
  private Long id;

  @Column(name = "criterion_code", nullable = false, length = 10)
  private String criterionCode;

  @Column(name = "speech_score", nullable = false, length = 10)
  private String speechScore;

  @Column(name = "observation", nullable = false, columnDefinition = "TEXT")
  private String observation;

  @Column(name = "improvement", nullable = false, columnDefinition = "TEXT")
  private String improvement;

  @Column(name = "report_id", nullable = false)
  private Long reportId;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(
      name = "report_id",
      insertable = false,
      updatable = false,
      foreignKey = @ForeignKey(name = "fk_ai_report_criterion_report"))
  private AiReport report;

  public static AiReportCriterion create(
      Long reportId,
      String criterionCode,
      String speechScore,
      String observation,
      String improvement) {
    AiReportCriterion criterion = new AiReportCriterion();
    criterion.reportId = reportId;
    criterion.criterionCode = criterionCode;
    criterion.speechScore = speechScore;
    criterion.observation = observation;
    criterion.improvement = improvement;
    return criterion;
  }
}
