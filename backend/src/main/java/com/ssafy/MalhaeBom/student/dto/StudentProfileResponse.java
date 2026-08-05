package com.ssafy.MalhaeBom.student.dto;

import com.ssafy.MalhaeBom.debate.domain.DebateRoomRole;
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
      OverallEvaluationResponse overallEvaluation,
      List<DebateHistoryResponse> debates) {
    return new StudentProfileResponse(
        student.getId(),
        student.getRealName(),
        student.getProfileImageId(),
        overallEvaluation,
        debates);
  }

  /**
   * 누적 종합 피드백 화면의 네 문단. {@code content}는 종합 총평이고 나머지 세 문단은
   * {@code user_ai_report.result_json}의 공개 리포트에서 꺼낸다. 정책 버전이 오래된
   * 행이나 결과 JSON이 없는 행은 세 문단이 {@code null}이다.
   */
  public record OverallEvaluationResponse(
      Long userReportId,
      String content,
      Integer sessionCount,
      String consistentStrengthsSummary,
      String notableGrowthSummary,
      String priorityNextAction,
      LocalDateTime createdAt) {}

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
