package com.ssafy.MalhaeBom.onboarding.repository;

import com.ssafy.MalhaeBom.onboarding.domain.TeacherInviteCode;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface TeacherInviteCodeRepository extends JpaRepository<TeacherInviteCode, Long> {

    boolean existsByCode(String code);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<TeacherInviteCode> findByCode(String code);
}
