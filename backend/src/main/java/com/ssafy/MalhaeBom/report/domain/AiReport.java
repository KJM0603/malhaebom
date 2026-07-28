package com.ssafy.MalhaeBom.report.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "ai_report")
public class AiReport {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "report_id")
  private Long id;

  @Column(name = "report_type", nullable = false, length = 20)
  private String reportType;

  @Column(name = "side", length = 10)
  private String side;

  @Column(name = "strategy_summary", columnDefinition = "TEXT")
  private String strategySummary;

  @Column(name = "priority_improvement", columnDefinition = "TEXT")
  private String priorityImprovement;

  @Column(name = "suggested_phrase", columnDefinition = "TEXT")
  private String suggestedPhrase;

  @Column(name = "final_report_snapshot", nullable = false, columnDefinition = "TEXT")
  private String finalReportSnapshot;

  @Column(name = "snapshot_format", nullable = false, length = 10)
  private String snapshotFormat;

  @Column(name = "created_at", nullable = false)
  private LocalDateTime createdAt;

  @Column(name = "debate_room_id", nullable = false)
  private Long debateRoomId;

  @Column(name = "debate_room_role_id")
  private Long debateRoomRoleId;
}
