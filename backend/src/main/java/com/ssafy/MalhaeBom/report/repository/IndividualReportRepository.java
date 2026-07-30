package com.ssafy.MalhaeBom.report.repository;

import com.ssafy.MalhaeBom.report.domain.IndividualReport;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IndividualReportRepository extends JpaRepository<IndividualReport, Long> {

  Optional<IndividualReport>
      findFirstByUserIdAndReportDebateRoomGroupIdOrderByReportCreatedAtDesc(
          Long userId, Long groupId);

  Optional<IndividualReport> findByUserIdAndReportDebateRoomId(Long userId, Long debateRoomId);
}
