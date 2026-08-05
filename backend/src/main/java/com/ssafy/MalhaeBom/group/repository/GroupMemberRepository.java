package com.ssafy.MalhaeBom.group.repository;

import com.ssafy.MalhaeBom.group.domain.GroupMember;
import com.ssafy.MalhaeBom.group.domain.GroupMemberId;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface GroupMemberRepository extends JpaRepository<GroupMember, GroupMemberId> {

  List<GroupMember> findAllByUserIdOrderByGroupIdDesc(Long userId);

  /** 탈퇴한 학생은 교사 화면에 노출하지 않는다. 계정은 soft delete 로 남지만 조회 대상에서 빠진다. */
  Page<GroupMember> findByGroupIdAndUserWithdrawnAtIsNullAndUserRealNameContainingIgnoreCase(
      Long groupId, String realName, Pageable pageable);
}
