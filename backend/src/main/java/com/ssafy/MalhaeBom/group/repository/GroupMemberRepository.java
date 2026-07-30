package com.ssafy.MalhaeBom.group.repository;

import com.ssafy.MalhaeBom.group.domain.GroupMember;
import com.ssafy.MalhaeBom.group.domain.GroupMemberId;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface GroupMemberRepository extends JpaRepository<GroupMember, GroupMemberId> {

  List<GroupMember> findAllByUserIdOrderByGroupIdDesc(Long userId);

  Page<GroupMember> findByGroupIdAndUserRealNameContainingIgnoreCase(
      Long groupId, String realName, Pageable pageable);
}
