package com.ssafy.MalhaeBom.student.dto;

import com.ssafy.MalhaeBom.debate.domain.DebateRoomRole;
import com.ssafy.MalhaeBom.debate.domain.DebateTranscript;
import com.ssafy.MalhaeBom.report.domain.TranscriptAiReport;
import java.time.LocalDateTime;
import java.util.List;

public record StudentDebateDetailResponse(
    Long debateRoomId,
    String roomName,
    String debateTopic,
    String debateType,
    String teamSide,
    String roleName,
    LocalDateTime createdAt,
    LocalDateTime endedAt,
    StudentEvaluationResponse evaluation,
    List<TranscriptResponse> transcripts) {

  public static StudentDebateDetailResponse from(
      DebateRoomRole role,
      StudentEvaluationResponse evaluation,
      List<TranscriptResponse> transcripts) {
    return new StudentDebateDetailResponse(
        role.getDebateRoomId(),
        role.getDebateRoom().getRoomName(),
        role.getDebateRoom().getDebateTopic(),
        role.getDebateRoom().getDebateType(),
        role.getDebateRoleDefinition().getTeamSide(),
        role.getDebateRoleDefinition().getRoleName(),
        role.getDebateRoom().getCreatedAt(),
        role.getDebateRoom().getEndedAt(),
        evaluation,
        transcripts);
  }

  public record TranscriptResponse(
      Long transcriptId,
      String content,
      LocalDateTime spokenAt,
      LocalDateTime endedAt,
      List<TranscriptReportResponse> aiReports) {

    public static TranscriptResponse from(
        DebateTranscript transcript, List<TranscriptAiReport> reports) {
      return new TranscriptResponse(
          transcript.getId(),
          transcript.getTranscriptContent(),
          transcript.getSpokenAt(),
          transcript.getEndedAt(),
          reports.stream().map(TranscriptReportResponse::from).toList());
    }
  }

  public record TranscriptReportResponse(
      Long transcriptReportId,
      String criterionCode,
      String quotedText,
      String observation,
      String improvement,
      String suggestedPhrase,
      LocalDateTime createdAt) {

    private static TranscriptReportResponse from(TranscriptAiReport report) {
      return new TranscriptReportResponse(
          report.getId(),
          report.getReportCriterion().getCriterionCode(),
          report.getQuotedText(),
          report.getObservation(),
          report.getImprovement(),
          report.getSuggestedPhrase(),
          report.getCreatedAt());
    }
  }
}
