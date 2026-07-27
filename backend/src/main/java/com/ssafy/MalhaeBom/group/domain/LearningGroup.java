package com.ssafy.MalhaeBom.group.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "learning_group")
public class LearningGroup {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "group_id")
    private Long groupId;

    @Column(name = "invite_code", nullable = false, length = 20, unique = true)
    private String inviteCode;

    @Column(name = "group_name", nullable = false, length = 100)
    private String groupName;

    @Column(name = "group_description", length = 500)
    private String groupDescription;

    @Column(name = "member_count", nullable = false)
    private int memberCount;

    @Column(name = "owner_user_id", nullable = false)
    private Long ownerUserId;

    public LearningGroup(
            String inviteCode,
            String groupName,
            String groupDescription,
            Long ownerUserId) {
        this.inviteCode = inviteCode;
        this.groupName = groupName;
        this.groupDescription = groupDescription;
        this.memberCount = 0;
        this.ownerUserId = ownerUserId;
    }

    public void increaseMemberCount() {
        memberCount++;
    }
}
