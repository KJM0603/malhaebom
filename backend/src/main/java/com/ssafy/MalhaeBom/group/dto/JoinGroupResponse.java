package com.ssafy.MalhaeBom.group.dto;

import com.ssafy.MalhaeBom.group.domain.LearningGroup;

public record JoinGroupResponse(
        Long groupId,
        String groupName) {
    public static JoinGroupResponse from(LearningGroup group) {
        return new JoinGroupResponse(group.getGroupId(), group.getGroupName());
    }
}
