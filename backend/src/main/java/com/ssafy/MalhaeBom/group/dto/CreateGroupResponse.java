package com.ssafy.MalhaeBom.group.dto;

import com.ssafy.MalhaeBom.group.domain.LearningGroup;

public record CreateGroupResponse(
        Long groupId,
        String groupName,
        String groupCode) {

    public static CreateGroupResponse from(LearningGroup group) {
        return new CreateGroupResponse(
                group.getGroupId(),
                group.getGroupName(),
                group.getInviteCode()
        );
    }
}
