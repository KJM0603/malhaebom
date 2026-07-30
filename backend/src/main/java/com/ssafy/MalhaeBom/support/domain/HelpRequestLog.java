package com.ssafy.MalhaeBom.support.domain;

import com.ssafy.MalhaeBom.debate.domain.DebateRoom;
import com.ssafy.MalhaeBom.user.domain.User;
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

  @Column(name = "created_at", nullable = false, columnDefinition = "TIMESTAMP(0)")
  @ColumnDefault("CURRENT_TIMESTAMP")
  private LocalDateTime createdAt;

  @Column(name = "debate_room_id", nullable = false)
  private Long debateRoomId;

  @Column(name = "requester_user_id", nullable = false)
  private Long requesterUserId;

  @Column(name = "handled_by_user_id")
  private Long handledByUserId;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(
      name = "debate_room_id",
      insertable = false,
      updatable = false,
      foreignKey = @ForeignKey(name = "fk_help_request_log_room"))
  private DebateRoom debateRoom;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(
      name = "requester_user_id",
      insertable = false,
      updatable = false,
      foreignKey = @ForeignKey(name = "fk_help_request_log_requester"))
  private User requester;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(
      name = "handled_by_user_id",
      insertable = false,
      updatable = false,
      foreignKey = @ForeignKey(name = "fk_help_request_log_handler"))
  private User handler;

  public HelpRequestLog(
      String reason,
      String etcText,
      Long debateRoomId,
      Long requesterUserId,
      Long targetTeacherUserId) {
    this.reason = reason;
    this.etcText = etcText;
    this.createdAt = LocalDateTime.now();
    this.debateRoomId = debateRoomId;
    this.requesterUserId = requesterUserId;
    this.handledByUserId = targetTeacherUserId;
  }
}
