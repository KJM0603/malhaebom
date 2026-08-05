package com.ssafy.MalhaeBom.report.repository;

import com.ssafy.MalhaeBom.report.domain.TranscriptAiReport;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TranscriptAiReportRepository extends JpaRepository<TranscriptAiReport, Long> {

  List<TranscriptAiReport> findAllByTranscriptIdOrderByCreatedAtAsc(Long transcriptId);
}
