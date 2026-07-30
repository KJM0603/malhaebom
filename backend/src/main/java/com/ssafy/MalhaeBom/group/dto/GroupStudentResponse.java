package com.ssafy.MalhaeBom.group.dto;

import com.ssafy.MalhaeBom.user.domain.User;

public record GroupStudentResponse(
    Long studentId,
    String realName,
    Integer profileImageId,
    long participationCount,
    RecentEvaluationResponse recentEvaluation) {

  public static GroupStudentResponse from(
      User user, long participationCount, RecentEvaluationResponse recentEvaluation) {
    return new GroupStudentResponse(
        user.getId(),
        user.getRealName(),
        user.getProfileImageId(),
        participationCount,
        recentEvaluation);
  }
}
