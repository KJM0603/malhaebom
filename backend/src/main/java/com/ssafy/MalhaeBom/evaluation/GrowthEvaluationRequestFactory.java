package com.ssafy.MalhaeBom.evaluation;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.report.domain.IndividualReport;
import com.ssafy.MalhaeBom.report.repository.IndividualReportRepository;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.time.ZoneId;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class GrowthEvaluationRequestFactory {

  private final IndividualReportRepository individualReportRepository;
  private final ObjectMapper objectMapper;

  public GrowthEvaluationRequestFactory(
      IndividualReportRepository individualReportRepository,
      ObjectMapper objectMapper) {
    this.individualReportRepository = individualReportRepository;
    this.objectMapper = objectMapper;
  }

  @Transactional(readOnly = true)
  public JsonNode create(Long userId) {
    List<IndividualReport> reports = new ArrayList<>(
        individualReportRepository
            .findTop5ByUserIdAndGrowthObservationJsonIsNotNullOrderByReportCreatedAtDesc(userId));
    if (reports.size() < 3) {
      return null;
    }
    Collections.reverse(reports);

    ObjectNode request = objectMapper.createObjectNode();
    request.put("user_id", userId);
    ArrayNode sessions = request.putArray("sessions");
    for (IndividualReport report : reports) {
      ObjectNode session = sessions.addObject();
      session.put("individual_report_id", report.getReportId());
      session.put("debate_room_id", report.getReport().getDebateRoomId());
      session.put(
          "completed_at",
          report.getReport().getCreatedAt().atZone(ZoneId.of("Asia/Seoul")).toOffsetDateTime()
              .toString());
      session.set("observation", parse(report.getGrowthObservationJson()));
    }
    return request;
  }

  private JsonNode parse(String json) {
    try {
      return objectMapper.readTree(json);
    } catch (JsonProcessingException exception) {
      throw new BusinessException(ErrorCode.AI_EVALUATION_FAILED);
    }
  }
}
