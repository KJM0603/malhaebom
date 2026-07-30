package com.ssafy.MalhaeBom.student.dto;

import com.ssafy.MalhaeBom.report.domain.AiReportCriterion;
import com.ssafy.MalhaeBom.report.domain.IndividualReport;
import java.time.LocalDateTime;
import java.util.List;

public record StudentEvaluationResponse(
    Long reportId,
    String priorityImprovement,
    LocalDateTime createdAt,
    List<CriterionResponse> criteria) {

  public static StudentEvaluationResponse from(
      IndividualReport report, List<AiReportCriterion> criteria) {
    return new StudentEvaluationResponse(
        report.getReportId(),
        report.getPriorityImprovement(),
        report.getReport().getCreatedAt(),
        criteria.stream().map(CriterionResponse::from).toList());
  }

  public record CriterionResponse(
      Long criterionId,
      String criterionCode,
      String speechScore,
      String observation,
      String improvement) {

    private static CriterionResponse from(AiReportCriterion criterion) {
      return new CriterionResponse(
          criterion.getId(),
          criterion.getCriterionCode(),
          criterion.getSpeechScore(),
          criterion.getObservation(),
          criterion.getImprovement());
    }
  }
}
