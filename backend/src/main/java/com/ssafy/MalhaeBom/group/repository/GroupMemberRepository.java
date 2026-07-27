package com.ssafy.MalhaeBom.group.repository;

import com.ssafy.MalhaeBom.group.entity.GroupMember;
import com.ssafy.MalhaeBom.group.entity.GroupMemberId;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GroupMemberRepository extends JpaRepository<GroupMember, GroupMemberId> {
}
