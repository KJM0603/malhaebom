package com.ssafy.MalhaeBom.student.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ssafy.MalhaeBom.report.domain.UserAiReport;
import com.ssafy.MalhaeBom.student.dto.StudentProfileResponse.OverallEvaluationResponse;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class OverallEvaluationAssemblerTests {

  private final OverallEvaluationAssembler assembler =
      new OverallEvaluationAssembler(new ObjectMapper());

  @Test
  void returnsNullWhenNoGrowthReportExists() {
    assertThat(assembler.from(null)).isNull();
  }

  @Test
  void readsFourParagraphsFromResultJson() {
    UserAiReport report =
        report(
            """
            {
              "consistent_strengths_summary": "존중하는 태도가 이어졌어요.",
              "notable_growth_summary": "반론이 날카로워졌어요.",
              "priority_next_action": "근거에 출처를 더해 보세요.",
              "overall_summary": "무시되는 값"
            }
            """);

    OverallEvaluationResponse response = assembler.from(report);

    assertThat(response.userReportId()).isEqualTo(50L);
    assertThat(response.content()).isEqualTo("종합 총평");
    assertThat(response.sessionCount()).isEqualTo(3);
    assertThat(response.consistentStrengthsSummary()).isEqualTo("존중하는 태도가 이어졌어요.");
    assertThat(response.notableGrowthSummary()).isEqualTo("반론이 날카로워졌어요.");
    assertThat(response.priorityNextAction()).isEqualTo("근거에 출처를 더해 보세요.");
  }

  /** 결과 JSON 없이 저장된 과거 행도 종합 총평은 그대로 보여 준다. */
  @Test
  void keepsSummaryWhenResultJsonIsMissing() {
    OverallEvaluationResponse response = assembler.from(report(null));

    assertThat(response.content()).isEqualTo("종합 총평");
    assertThat(response.consistentStrengthsSummary()).isNull();
    assertThat(response.notableGrowthSummary()).isNull();
    assertThat(response.priorityNextAction()).isNull();
  }

  /** 결과 JSON이 깨져도 마이페이지 조회 전체를 실패시키지 않는다. */
  @Test
  void keepsSummaryWhenResultJsonIsUnreadable() {
    OverallEvaluationResponse response = assembler.from(report("{not json"));

    assertThat(response.content()).isEqualTo("종합 총평");
    assertThat(response.consistentStrengthsSummary()).isNull();
  }

  @Test
  void treatsBlankParagraphAsMissing() {
    OverallEvaluationResponse response =
        assembler.from(report("{\"consistent_strengths_summary\": \"   \"}"));

    assertThat(response.consistentStrengthsSummary()).isNull();
  }

  private UserAiReport report(String resultJson) {
    UserAiReport report = mock(UserAiReport.class);
    when(report.getId()).thenReturn(50L);
    when(report.getContent()).thenReturn("종합 총평");
    when(report.getSessionCount()).thenReturn(3);
    when(report.getResultJson()).thenReturn(resultJson);
    when(report.getCreatedAt()).thenReturn(LocalDateTime.of(2026, 8, 5, 12, 0));
    return report;
  }
}
