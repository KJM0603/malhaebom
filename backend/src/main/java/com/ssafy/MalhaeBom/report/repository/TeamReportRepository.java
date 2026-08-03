package com.ssafy.MalhaeBom.report.repository;

import com.ssafy.MalhaeBom.report.domain.TeamReport;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TeamReportRepository extends JpaRepository<TeamReport, Long> {

  /** 한 토론방의 팀 리포트. AFF 가 NEG 보다 먼저 오도록 side 오름차순으로 정렬한다. */
  List<TeamReport> findAllByReportDebateRoomIdOrderBySideAsc(Long debateRoomId);
}
