package com.ssafy.MalhaeBom.report.repository;

import com.ssafy.MalhaeBom.report.domain.IndividualReport;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IndividualReportRepository extends JpaRepository<IndividualReport, Long> {

  Optional<IndividualReport>
      findFirstByDebateRoomRoleUserIdAndReportDebateRoomGroupIdOrderByReportCreatedAtDesc(
          Long userId, Long groupId);

  Optional<IndividualReport> findByDebateRoomRoleId(Long debateRoomRoleId);
}
