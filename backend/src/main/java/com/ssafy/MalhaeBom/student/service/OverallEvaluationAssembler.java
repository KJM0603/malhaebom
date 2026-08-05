package com.ssafy.MalhaeBom.student.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ssafy.MalhaeBom.report.domain.UserAiReport;
import com.ssafy.MalhaeBom.student.dto.StudentProfileResponse.OverallEvaluationResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 누적 종합 피드백 화면용 응답을 만든다.
 *
 * <p>{@code user_ai_report.content}에는 종합 총평만 저장하고 나머지 세 문단은
 * {@code result_json}의 공개 리포트에 있다. 이 컴포넌트가 그 JSON을 읽어 화면이 쓰는
 * 평면 구조로 바꾼다. 결과 JSON을 읽지 못해도 마이페이지 전체가 실패하면 안 되므로
 * 종합 총평만 채우고 나머지는 {@code null}로 둔다.
 */
@Slf4j
@Component
public class OverallEvaluationAssembler {

  private final ObjectMapper objectMapper;

  public OverallEvaluationAssembler(ObjectMapper objectMapper) {
    this.objectMapper = objectMapper;
  }

  public OverallEvaluationResponse from(UserAiReport report) {
    if (report == null) {
      return null;
    }
    JsonNode publicReport = parse(report.getId(), report.getResultJson());
    return new OverallEvaluationResponse(
        report.getId(),
        report.getContent(),
        report.getSessionCount(),
        text(publicReport, "consistent_strengths_summary"),
        text(publicReport, "notable_growth_summary"),
        text(publicReport, "priority_next_action"),
        report.getCreatedAt());
  }

  private JsonNode parse(Long userReportId, String resultJson) {
    if (resultJson == null || resultJson.isBlank()) {
      return null;
    }
    try {
      return objectMapper.readTree(resultJson);
    } catch (Exception exception) {
      log.warn("Growth result JSON is unreadable: userReportId={}", userReportId, exception);
      return null;
    }
  }

  private String text(JsonNode publicReport, String field) {
    if (publicReport == null) {
      return null;
    }
    JsonNode value = publicReport.get(field);
    if (value == null || value.isNull()) {
      return null;
    }
    String text = value.asText();
    return text.isBlank() ? null : text;
  }
}
