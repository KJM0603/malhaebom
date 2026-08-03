package com.ssafy.MalhaeBom.student.dto;

import com.ssafy.MalhaeBom.report.domain.AiReportCriterion;
import com.ssafy.MalhaeBom.report.domain.TeamReport;
import java.util.List;

public record StudentTeamEvaluationResponse(
    Long reportId,
    String teamName,
    String side,
    String strategySummary,
    String priorityImprovement,
    List<StudentEvaluationResponse.CriterionResponse> criteria) {

  public static StudentTeamEvaluationResponse from(
      TeamReport report, List<AiReportCriterion> criteria) {
    return new StudentTeamEvaluationResponse(
        report.getReportId(),
        report.getTeamName(),
        report.getSide(),
        report.getStrategySummary(),
        report.getPriorityImprovement(),
        criteria.stream().map(StudentEvaluationResponse.CriterionResponse::from).toList());
  }
}
