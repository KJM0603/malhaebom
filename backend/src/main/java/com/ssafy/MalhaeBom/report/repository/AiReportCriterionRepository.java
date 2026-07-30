package com.ssafy.MalhaeBom.report.repository;

import com.ssafy.MalhaeBom.report.domain.AiReportCriterion;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AiReportCriterionRepository extends JpaRepository<AiReportCriterion, Long> {

  List<AiReportCriterion> findAllByReportIdOrderByCriterionCodeAsc(Long reportId);
}
