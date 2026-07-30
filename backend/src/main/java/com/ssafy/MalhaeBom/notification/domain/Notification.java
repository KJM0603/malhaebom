package com.ssafy.MalhaeBom.notification.domain;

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
@Table(name = "notifications")
public class Notification {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "notification_id")
  private Long id;

  @Column(nullable = false, length = 30)
  private String type;

  @Column(name = "reference_id")
  private Long referenceId;

  @Column(nullable = false, length = 255)
  private String message;

  @Column(name = "is_read", nullable = false)
  @ColumnDefault("false")
  private boolean read;

  @Column(name = "created_at", nullable = false, columnDefinition = "TIMESTAMP(0)")
  @ColumnDefault("CURRENT_TIMESTAMP")
  private LocalDateTime createdAt;

  @Column(name = "recipient_user_id", nullable = false)
  private Long recipientUserId;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(
      name = "recipient_user_id",
      insertable = false,
      updatable = false,
      foreignKey = @ForeignKey(name = "fk_notifications_recipient"))
  private User recipient;

  public Notification(String type, Long referenceId, String message, Long recipientUserId) {
    this.type = type;
    this.referenceId = referenceId;
    this.message = message;
    this.read = false;
    this.createdAt = LocalDateTime.now();
    this.recipientUserId = recipientUserId;
  }

  public void markRead() {
    this.read = true;
  }
}
