package com.ssafy.MalhaeBom.report.domain;

import com.ssafy.MalhaeBom.debate.domain.DebateRoom;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "final_report")
public class FinalReport {

  @Id
  @Column(name = "debate_room_id")
  private Long debateRoomId;

  @Column(name = "total_report", columnDefinition = "JSON")
  private String totalReport;

  @Column(name = "created_at", columnDefinition = "TIMESTAMP(0)")
  private LocalDateTime createdAt;

  @OneToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(
      name = "debate_room_id",
      insertable = false,
      updatable = false,
      foreignKey = @ForeignKey(name = "fk_final_report_room"))
  private DebateRoom debateRoom;
}
