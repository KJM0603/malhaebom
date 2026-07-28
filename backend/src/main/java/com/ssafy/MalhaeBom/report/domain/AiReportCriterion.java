package com.ssafy.MalhaeBom.report.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "ai_report_criterion")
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
}
