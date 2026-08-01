package com.ssafy.MalhaeBom.report.domain;

import com.ssafy.MalhaeBom.debate.domain.DebateRoom;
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

  @Column(name = "created_at", columnDefinition = "TIMESTAMP(0)")
  @ColumnDefault("CURRENT_TIMESTAMP")
  private LocalDateTime createdAt;

  @Column(name = "debate_room_id", nullable = false)
  private Long debateRoomId;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(
      name = "debate_room_id",
      insertable = false,
      updatable = false,
      foreignKey = @ForeignKey(name = "fk_ai_report_room"))
  private DebateRoom debateRoom;

  public static AiReport create(Long debateRoomId) {
    AiReport report = new AiReport();
    report.debateRoomId = debateRoomId;
    report.createdAt = LocalDateTime.now();
    return report;
  }

}
