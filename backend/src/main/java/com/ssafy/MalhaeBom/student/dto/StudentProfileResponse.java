package com.ssafy.MalhaeBom.student.dto;

import com.ssafy.MalhaeBom.debate.domain.DebateRoomRole;
import com.ssafy.MalhaeBom.report.domain.UserAiReport;
import com.ssafy.MalhaeBom.user.domain.User;
import java.time.LocalDateTime;
import java.util.List;

public record StudentProfileResponse(
    Long studentId,
    String realName,
    Integer profileImageId,
    OverallEvaluationResponse overallEvaluation,
    List<DebateHistoryResponse> debates) {

  public static StudentProfileResponse from(
      User student,
      UserAiReport overallEvaluation,
      List<DebateHistoryResponse> debates) {
    return new StudentProfileResponse(
        student.getId(),
        student.getRealName(),
        student.getProfileImageId(),
        OverallEvaluationResponse.from(overallEvaluation),
        debates);
  }

  public record OverallEvaluationResponse(Long userReportId, String content, LocalDateTime createdAt) {

    private static OverallEvaluationResponse from(UserAiReport report) {
      return report == null
          ? null
          : new OverallEvaluationResponse(report.getId(), report.getContent(), report.getCreatedAt());
    }
  }

  public record DebateHistoryResponse(
      Long debateRoomId,
      Long groupId,
      String groupName,
      String roomName,
      String debateTopic,
      String debateType,
      String teamSide,
      String roleName,
      LocalDateTime createdAt,
      LocalDateTime endedAt,
      StudentEvaluationResponse evaluation) {

    public static DebateHistoryResponse from(
        DebateRoomRole role, StudentEvaluationResponse evaluation) {
      return new DebateHistoryResponse(
          role.getDebateRoomId(),
          role.getDebateRoom().getGroupId(),
          role.getDebateRoom().getGroup().getGroupName(),
          role.getDebateRoom().getRoomName(),
          role.getDebateRoom().getDebateTopic(),
          role.getDebateRoom().getDebateType(),
          role.getDebateRoleDefinition().getTeamSide(),
          role.getDebateRoleDefinition().getRoleName(),
          role.getDebateRoom().getCreatedAt(),
          role.getDebateRoom().getEndedAt(),
          evaluation);
    }
  }
}
