package com.ssafy.MalhaeBom.group.repository;

import com.ssafy.MalhaeBom.group.domain.LearningGroup;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface LearningGroupRepository extends JpaRepository<LearningGroup, Long> {

  boolean existsByInviteCode(String inviteCode);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<LearningGroup> findByInviteCode(String inviteCode);

  List<LearningGroup> findAllByOwnerUserIdOrderByGroupIdDesc(Long ownerUserId);

  boolean existsByGroupIdAndOwnerUserId(Long groupId, Long ownerUserId);
}
