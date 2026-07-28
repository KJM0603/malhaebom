package com.ssafy.MalhaeBom.support.domain;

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
@Table(name = "help_request_log")
public class HelpRequestLog {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "request_id")
  private Long id;

  @Column(nullable = false, length = 20)
  private String reason;

  @Column(name = "etc_text", length = 255)
  private String etcText;

  @Column(name = "created_at", nullable = false)
  private LocalDateTime createdAt;

  @Column(name = "debate_room_id", nullable = false)
  private Long debateRoomId;

  @Column(name = "requester_user_id", nullable = false)
  private Long requesterUserId;

  @Column(name = "handled_by_user_id")
  private Long handledByUserId;
}
