package com.ssafy.MalhaeBom.debate.domain;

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
@Table(name = "debate_section")
public class DebateSection {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "section_id")
  private Long id;

  @Column(name = "section_type", nullable = false, length = 30)
  private String sectionType;

  @Column(name = "sequence_no", nullable = false)
  private int sequenceNo;

  @Column(name = "started_at", nullable = false, columnDefinition = "TIMESTAMP(3)")
  private LocalDateTime startedAt;

  @Column(name = "ended_at", columnDefinition = "TIMESTAMP(3)")
  private LocalDateTime endedAt;

  @Column(name = "created_at", nullable = false, columnDefinition = "TIMESTAMP(0)")
  @ColumnDefault("CURRENT_TIMESTAMP")
  private LocalDateTime createdAt;

  @Column(name = "debate_room_id", nullable = false)
  private Long debateRoomId;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(
      name = "debate_room_id",
      insertable = false,
      updatable = false,
      foreignKey = @ForeignKey(name = "fk_debate_section_room"))
  private DebateRoom debateRoom;
}
