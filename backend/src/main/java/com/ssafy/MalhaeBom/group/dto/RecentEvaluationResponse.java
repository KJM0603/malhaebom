package com.ssafy.MalhaeBom.group.dto;

import com.ssafy.MalhaeBom.report.domain.IndividualReport;
import com.ssafy.MalhaeBom.report.domain.AiReportCriterion;
import java.time.LocalDateTime;
import java.util.List;

public record RecentEvaluationResponse(
    Long reportId,
    String summary,
    LocalDateTime createdAt,
    List<CriterionScoreResponse> criterionScores) {

  public static RecentEvaluationResponse from(
      IndividualReport report, List<AiReportCriterion> criteria) {
    return new RecentEvaluationResponse(
        report.getReportId(),
        report.getPriorityImprovement(),
        report.getReport().getCreatedAt(),
        criteria.stream().map(CriterionScoreResponse::from).toList());
  }
}
