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
    EvaluationStatus evaluationStatus,
    List<StudentTeamEvaluationResponse> teamEvaluations,
    StudentEvaluationResponse personalEvaluation,
    List<TranscriptResponse> transcripts) {

  public static StudentDebateDetailResponse from(
      DebateRoomRole role,
      EvaluationStatus evaluationStatus,
      List<StudentTeamEvaluationResponse> teamEvaluations,
      StudentEvaluationResponse personalEvaluation,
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
        evaluationStatus,
        teamEvaluations,
        personalEvaluation,
        transcripts);
  }

  /** 토론방 전체 참가자의 발언. 조회 대상 학생의 발언에만 aiReports 가 채워진다. */
  public record TranscriptResponse(
      Long transcriptId,
      Long userId,
      String name,
      Integer profileImageId,
      String teamSide,
      String roleName,
      String content,
      LocalDateTime spokenAt,
      LocalDateTime endedAt,
      List<TranscriptReportResponse> aiReports) {

    public static TranscriptResponse from(
        DebateTranscript transcript,
        DebateRoomRole speakerRole,
        List<TranscriptAiReport> reports) {
      return new TranscriptResponse(
          transcript.getId(),
          speakerRole.getUserId(),
          speakerRole.getUser() == null ? null : speakerRole.getUser().getRealName(),
          speakerRole.getUser() == null ? null : speakerRole.getUser().getProfileImageId(),
          speakerRole.getDebateRoleDefinition().getTeamSide(),
          speakerRole.getDebateRoleDefinition().getRoleName(),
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
