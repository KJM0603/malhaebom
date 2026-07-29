package com.ssafy.MalhaeBom.report.domain;

import com.ssafy.MalhaeBom.debate.domain.DebateRoom;
import com.ssafy.MalhaeBom.debate.domain.DebateRoomRole;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;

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

  @Column(name = "created_at", nullable = false, columnDefinition = "TIMESTAMP(0)")
  @ColumnDefault("CURRENT_TIMESTAMP")
  private LocalDateTime createdAt;

  @Column(name = "debate_room_id", nullable = false)
  private Long debateRoomId;

  @Column(name = "debate_room_role_id")
  private Long debateRoomRoleId;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(
      name = "debate_room_id",
      insertable = false,
      updatable = false,
      foreignKey = @ForeignKey(name = "fk_ai_report_room"))
  private DebateRoom debateRoom;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(
      name = "debate_room_role_id",
      insertable = false,
      updatable = false,
      foreignKey = @ForeignKey(name = "fk_ai_report_role"))
  private DebateRoomRole debateRoomRole;
}
