package com.ssafy.MalhaeBom.evaluation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ssafy.MalhaeBom.report.domain.AiReport;
import com.ssafy.MalhaeBom.report.domain.IndividualReport;
import com.ssafy.MalhaeBom.report.repository.IndividualReportRepository;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class GrowthEvaluationRequestFactoryTests {

  private final IndividualReportRepository repository = mock(IndividualReportRepository.class);
  private final GrowthEvaluationRequestFactory factory =
      new GrowthEvaluationRequestFactory(repository, new ObjectMapper());

  @Test
  void returnsNullWhenOnlyOneEligibleReportExists() {
    IndividualReport only = report(1L, 11L, LocalDateTime.of(2026, 8, 1, 10, 0));
    when(repository
            .findTop5ByUserIdAndGrowthObservationJsonIsNotNullOrderByReportCreatedAtDesc(101L))
        .thenReturn(List.of(only));

    assertThat(factory.create(101L)).isNull();
  }

  @Test
  void createsGrowthRequestWhenTwoEligibleReportsExist() {
    IndividualReport older = report(1L, 11L, LocalDateTime.of(2026, 8, 1, 10, 0));
    IndividualReport newer = report(2L, 12L, LocalDateTime.of(2026, 8, 2, 10, 0));
    when(repository
            .findTop5ByUserIdAndGrowthObservationJsonIsNotNullOrderByReportCreatedAtDesc(101L))
        .thenReturn(List.of(newer, older));

    JsonNode request = factory.create(101L);

    assertThat(request).isNotNull();
    assertThat(request.path("user_id").asLong()).isEqualTo(101L);
    assertThat(request.path("sessions").size()).isEqualTo(2);
    assertThat(request.path("sessions").get(0).path("individual_report_id").asLong())
        .isEqualTo(1L);
    assertThat(request.path("sessions").get(1).path("individual_report_id").asLong())
        .isEqualTo(2L);
  }

  private IndividualReport report(Long reportId, Long debateRoomId, LocalDateTime createdAt) {
    IndividualReport individualReport = mock(IndividualReport.class);
    AiReport aiReport = mock(AiReport.class);
    when(individualReport.getReportId()).thenReturn(reportId);
    when(individualReport.getGrowthObservationJson()).thenReturn("{}");
    when(individualReport.getReport()).thenReturn(aiReport);
    when(aiReport.getDebateRoomId()).thenReturn(debateRoomId);
    when(aiReport.getCreatedAt()).thenReturn(createdAt);
    return individualReport;
  }
}
