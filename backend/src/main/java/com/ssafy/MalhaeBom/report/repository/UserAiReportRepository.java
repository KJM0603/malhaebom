package com.ssafy.MalhaeBom.report.repository;

import com.ssafy.MalhaeBom.report.domain.UserAiReport;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserAiReportRepository extends JpaRepository<UserAiReport, Long> {

  Optional<UserAiReport> findFirstByUserIdOrderByCreatedAtDesc(Long userId);

  boolean existsByUserIdAndInputFingerprint(Long userId, String inputFingerprint);
}
