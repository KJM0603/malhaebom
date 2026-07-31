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
@Table(name = "debate_transcript")
public class DebateTranscript {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "transcript_id")
  private Long id;

  @Column(name = "transcript_content", nullable = false, columnDefinition = "TEXT")
  private String transcriptContent;

  @Column(name = "spoken_at", nullable = false, columnDefinition = "TIMESTAMP(3)")
  private LocalDateTime spokenAt;

  @Column(name = "ended_at", nullable = false, columnDefinition = "TIMESTAMP(3)")
  private LocalDateTime endedAt;

  @Column(name = "created_at", nullable = false, columnDefinition = "TIMESTAMP(0)")
  @ColumnDefault("CURRENT_TIMESTAMP")
  private LocalDateTime createdAt;

  @Column(name = "debate_room_role_id", nullable = false)
  private Long debateRoomRoleId;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(
      name = "debate_room_role_id",
      insertable = false,
      updatable = false,
      foreignKey = @ForeignKey(name = "fk_debate_transcript_role"))
  private DebateRoomRole debateRoomRole;

  public static DebateTranscript create(
      Long debateRoomRoleId, LocalDateTime spokenAt, LocalDateTime endedAt) {
    DebateTranscript transcript = new DebateTranscript();
    transcript.transcriptContent = "";
    transcript.spokenAt = spokenAt;
    transcript.endedAt = endedAt;
    transcript.createdAt = LocalDateTime.now();
    transcript.debateRoomRoleId = debateRoomRoleId;
    return transcript;
  }

  public void updateTranscriptContent(String content) {
    this.transcriptContent = content == null ? "" : content;
  }

  public void updateEndedAt(LocalDateTime endedAt) {
    this.endedAt = endedAt;
  }

  public void updateTiming(LocalDateTime spokenAt, LocalDateTime endedAt) {
    this.spokenAt = spokenAt;
    this.endedAt = endedAt;
  }

}
