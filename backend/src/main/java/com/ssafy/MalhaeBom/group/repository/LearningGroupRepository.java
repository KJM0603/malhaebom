package com.ssafy.MalhaeBom.group.repository;

import com.ssafy.MalhaeBom.group.domain.LearningGroup;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface LearningGroupRepository extends JpaRepository<LearningGroup, Long> {

    boolean existsByInviteCode(String inviteCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<LearningGroup> findByInviteCode(String inviteCode);
}
