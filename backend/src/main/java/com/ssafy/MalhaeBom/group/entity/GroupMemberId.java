package com.ssafy.MalhaeBom.group.entity;

import java.io.Serializable;
import java.util.Objects;

public class GroupMemberId implements Serializable {

    private Long userId;
    private Long groupId;

    public GroupMemberId() {
    }

    public GroupMemberId(Long userId, Long groupId) {
        this.userId = userId;
        this.groupId = groupId;
    }

    public Long getUserId() {
        return userId;
    }

    public Long getGroupId() {
        return groupId;
    }

    @Override
    public boolean equals(Object object) {
        if (this == object) {
            return true;
        }
        if (!(object instanceof GroupMemberId other)) {
            return false;
        }
        return Objects.equals(userId, other.userId) && Objects.equals(groupId, other.groupId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(userId, groupId);
    }
}
