package com.ssafy.MalhaeBom.group.dto;

import com.ssafy.MalhaeBom.group.domain.LearningGroup;

public record GroupResponse(
        Long groupId,
        String groupName,
        String groupDescription,
        String inviteCode,
        int memberCount) {

    public static GroupResponse from(LearningGroup group) {
        return new GroupResponse(
                group.getGroupId(),
                group.getGroupName(),
                group.getGroupDescription(),
                group.getInviteCode(),
                group.getMemberCount());
    }
}
