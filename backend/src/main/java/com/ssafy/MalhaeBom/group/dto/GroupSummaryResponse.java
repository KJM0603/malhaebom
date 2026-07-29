package com.ssafy.MalhaeBom.group.dto;

import com.ssafy.MalhaeBom.group.domain.LearningGroup;

public record GroupSummaryResponse(
    Long groupId,
    String groupName,
    String groupDescription,
    int memberCount,
    String inviteCode) {

  public static GroupSummaryResponse from(LearningGroup group, boolean includeInviteCode) {
    return new GroupSummaryResponse(
        group.getGroupId(),
        group.getGroupName(),
        group.getGroupDescription(),
        group.getMemberCount(),
        includeInviteCode ? group.getInviteCode() : null);
  }
}
