package com.ssafy.MalhaeBom.evaluation;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.debate.repository.DebateTranscriptRepository;
import com.ssafy.MalhaeBom.report.domain.AiReport;
import com.ssafy.MalhaeBom.report.domain.AiReportCriterion;
import com.ssafy.MalhaeBom.report.domain.FinalReport;
import com.ssafy.MalhaeBom.report.domain.IndividualReport;
import com.ssafy.MalhaeBom.report.domain.TeamReport;
import com.ssafy.MalhaeBom.report.domain.TranscriptAiReport;
import com.ssafy.MalhaeBom.report.domain.UserAiReport;
import com.ssafy.MalhaeBom.report.repository.AiReportCriterionRepository;
import com.ssafy.MalhaeBom.report.repository.AiReportRepository;
import com.ssafy.MalhaeBom.report.repository.FinalReportRepository;
import com.ssafy.MalhaeBom.report.repository.IndividualReportRepository;
import com.ssafy.MalhaeBom.report.repository.TeamReportRepository;
import com.ssafy.MalhaeBom.report.repository.TranscriptAiReportRepository;
import com.ssafy.MalhaeBom.report.repository.UserAiReportRepository;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class EvaluationReportWriter {

  private final ObjectMapper objectMapper;
  private final AiReportRepository aiReportRepository;
  private final TeamReportRepository teamReportRepository;
  private final IndividualReportRepository individualReportRepository;
  private final AiReportCriterionRepository criterionRepository;
  private final TranscriptAiReportRepository transcriptReportRepository;
  private final FinalReportRepository finalReportRepository;
  private final UserAiReportRepository userAiReportRepository;
  private final DebateTranscriptRepository transcriptRepository;

  public EvaluationReportWriter(
      ObjectMapper objectMapper,
      AiReportRepository aiReportRepository,
      TeamReportRepository teamReportRepository,
      IndividualReportRepository individualReportRepository,
      AiReportCriterionRepository criterionRepository,
      TranscriptAiReportRepository transcriptReportRepository,
      FinalReportRepository finalReportRepository,
      UserAiReportRepository userAiReportRepository,
      DebateTranscriptRepository transcriptRepository) {
    this.objectMapper = objectMapper;
    this.aiReportRepository = aiReportRepository;
    this.teamReportRepository = teamReportRepository;
    this.individualReportRepository = individualReportRepository;
    this.criterionRepository = criterionRepository;
    this.transcriptReportRepository = transcriptReportRepository;
    this.finalReportRepository = finalReportRepository;
    this.userAiReportRepository = userAiReportRepository;
    this.transcriptRepository = transcriptRepository;
  }

  @Transactional
  public StoredEvaluation save(Long debateRoomId, JsonNode result) {
    if (finalReportRepository.existsById(debateRoomId)) {
      throw new BusinessException(ErrorCode.EVALUATION_ALREADY_EXISTS);
    }
    if (!debateRoomId.equals(requiredLong(result, "debate_room_id"))) {
      throw new BusinessException(ErrorCode.AI_EVALUATION_FAILED);
    }

    int teamCount = 0;
    for (JsonNode team : requiredArray(result, "team_reports")) {
      AiReport report = aiReportRepository.saveAndFlush(AiReport.create(debateRoomId));
      teamReportRepository.save(TeamReport.create(
          report.getId(),
          requiredText(team, "team_name"),
          requiredText(team, "side"),
          requiredText(team, "strategy_summary"),
          requiredText(team, "priority_improvement")));
      saveCriteria(report.getId(), requiredArray(team, "criteria"));
      teamCount++;
    }

    List<Long> userIds = new ArrayList<>();
    for (JsonNode individual : requiredArray(result, "individual_reports")) {
      Long userId = requiredLong(individual, "user_id");
      AiReport report = aiReportRepository.saveAndFlush(AiReport.create(debateRoomId));
      individualReportRepository.save(IndividualReport.create(
          report.getId(),
          userId,
          requiredText(individual, "priority_improvement"),
          json(required(individual, "growth_observation"))));
      Map<String, AiReportCriterion> criteria =
          saveCriteria(report.getId(), requiredArray(individual, "criteria"));
      saveUtteranceFeedbacks(
          debateRoomId,
          userId,
          criteria,
          requiredArray(individual, "utterance_feedbacks"));
      userIds.add(userId);
    }

    finalReportRepository.save(FinalReport.create(debateRoomId, json(result)));
    return new StoredEvaluation(debateRoomId, teamCount, userIds);
  }

  @Transactional
  public boolean saveGrowth(Long userId, JsonNode growthResult) {
    if (!"ready".equals(requiredText(growthResult, "status"))) {
      return false;
    }
    String fingerprint = requiredText(growthResult, "input_fingerprint");
    if (userAiReportRepository.existsByUserIdAndInputFingerprint(userId, fingerprint)) {
      return false;
    }
    JsonNode publicReport = required(growthResult, "public_report");
    JsonNode audit = required(growthResult, "audit");
    userAiReportRepository.save(UserAiReport.create(
        userId,
        requiredText(publicReport, "overall_summary"),
        required(publicReport, "session_count").asInt(),
        OffsetDateTime.parse(requiredText(publicReport, "window_from")).toLocalDateTime(),
        OffsetDateTime.parse(requiredText(publicReport, "window_to")).toLocalDateTime(),
        json(required(growthResult, "source_individual_report_ids")),
        json(publicReport),
        json(audit),
        fingerprint,
        requiredText(audit, "growth_policy_version")));
    return true;
  }

  private Map<String, AiReportCriterion> saveCriteria(
      Long reportId,
      JsonNode criteriaNode) {
    Map<String, AiReportCriterion> saved = new HashMap<>();
    for (JsonNode criterion : criteriaNode) {
      String code = requiredText(criterion, "criterion_code");
      AiReportCriterion entity = criterionRepository.saveAndFlush(
          AiReportCriterion.create(
              reportId,
              code,
              mapRating(requiredText(criterion, "rating")),
              requiredText(criterion, "observation"),
              requiredText(criterion, "improvement")));
      saved.put(code, entity);
    }
    return saved;
  }

  private void saveUtteranceFeedbacks(
      Long debateRoomId,
      Long userId,
      Map<String, AiReportCriterion> criteria,
      JsonNode utteranceFeedbacks) {
    for (JsonNode utterance : utteranceFeedbacks) {
      Long transcriptId = requiredLong(utterance, "transcript_id");
      if (!transcriptRepository.existsEvaluationTarget(transcriptId, userId, debateRoomId)) {
        throw new BusinessException(ErrorCode.AI_EVALUATION_FAILED);
      }
      for (JsonNode feedback : requiredArray(utterance, "feedbacks")) {
        String code = requiredText(feedback, "criterion_code");
        AiReportCriterion criterion = criteria.get(code);
        if (criterion == null) {
          throw new BusinessException(ErrorCode.AI_EVALUATION_FAILED);
        }
        transcriptReportRepository.save(TranscriptAiReport.create(
            transcriptId,
            criterion.getId(),
            requiredText(feedback, "quoted_text"),
            requiredText(feedback, "observation"),
            requiredText(feedback, "improvement"),
            optionalText(feedback, "suggested_phrase")));
      }
    }
  }

  private String mapRating(String rating) {
    return switch (rating) {
      case "strong" -> "잘함";
      case "partial" -> "부분수행";
      case "needs_improvement" -> "개선필요";
      case "not_assessable" -> "판단불가";
      default -> throw new BusinessException(ErrorCode.AI_EVALUATION_FAILED);
    };
  }

  private JsonNode required(JsonNode node, String field) {
    if (node == null || node.isNull() || !node.has(field) || node.get(field).isNull()) {
      throw new BusinessException(ErrorCode.AI_EVALUATION_FAILED);
    }
    return node.get(field);
  }

  private JsonNode requiredArray(JsonNode node, String field) {
    JsonNode value = required(node, field);
    if (!value.isArray()) {
      throw new BusinessException(ErrorCode.AI_EVALUATION_FAILED);
    }
    return value;
  }

  private String requiredText(JsonNode node, String field) {
    String value = required(node, field).asText();
    if (value.isBlank()) {
      throw new BusinessException(ErrorCode.AI_EVALUATION_FAILED);
    }
    return value;
  }

  private String optionalText(JsonNode node, String field) {
    JsonNode value = node.get(field);
    return value == null || value.isNull() ? null : value.asText();
  }

  private Long requiredLong(JsonNode node, String field) {
    JsonNode value = required(node, field);
    if (!value.canConvertToLong()) {
      throw new BusinessException(ErrorCode.AI_EVALUATION_FAILED);
    }
    return value.asLong();
  }

  private String json(JsonNode node) {
    try {
      return objectMapper.writeValueAsString(node);
    } catch (JsonProcessingException exception) {
      throw new BusinessException(ErrorCode.AI_EVALUATION_FAILED);
    }
  }

  public record StoredEvaluation(
      Long debateRoomId,
      int teamReportCount,
      List<Long> userIds) {}
}
