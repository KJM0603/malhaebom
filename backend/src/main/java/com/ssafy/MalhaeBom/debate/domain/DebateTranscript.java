package com.ssafy.MalhaeBom.debate.domain;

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
@Table(name = "debate_transcript")
public class DebateTranscript {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "transcript_id")
  private Long id;

  @Column(name = "transcript_content", nullable = false, columnDefinition = "TEXT")
  private String transcriptContent;

  @Column(name = "spoken_at", nullable = false)
  private LocalDateTime spokenAt;

  @Column(name = "ended_at", nullable = false)
  private LocalDateTime endedAt;

  @Column(name = "created_at", nullable = false)
  private LocalDateTime createdAt;

  @Column(name = "debate_room_role_id", nullable = false)
  private Long debateRoomRoleId;

  @Column(name = "section_id", nullable = false)
  private Long sectionId;
}
