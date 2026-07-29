package com.ssafy.MalhaeBom.onboarding.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import org.hibernate.annotations.ColumnDefault;

@Entity
@Table(
    name = "teacher_invite_code",
    uniqueConstraints = @jakarta.persistence.UniqueConstraint(name = "uq_teacher_invite_code_code", columnNames = "code"))
public class TeacherInviteCode {

  @Id
  @Column(name = "code_id")
  private Long id;

  @Column(nullable = false, length = 20)
  private String code;

  @Column(name = "school_name")
  private String schoolName;

  @Column(name = "max_uses")
  private Integer maxUses;

  @Column(name = "used_count", nullable = false)
  @ColumnDefault("0")
  private int usedCount;

  @Column(name = "issued_at", nullable = false, columnDefinition = "TIMESTAMP(0)")
  @ColumnDefault("CURRENT_TIMESTAMP")
  private LocalDateTime issuedAt;

  @Column(name = "expires_at", columnDefinition = "TIMESTAMP(0)")
  private LocalDateTime expiresAt;

  protected TeacherInviteCode() {}

  public TeacherInviteCode(
      Long id,
      String code,
      String schoolName,
      Integer maxUses,
      LocalDateTime issuedAt,
      LocalDateTime expiresAt) {
    this.id = id;
    this.code = code;
    this.schoolName = schoolName;
    this.maxUses = maxUses;
    this.issuedAt = issuedAt;
    this.expiresAt = expiresAt;
  }

  public boolean isUsableAt(LocalDateTime now) {
    boolean hasCapacity = maxUses == null || usedCount < maxUses;
    boolean isNotExpired = expiresAt == null || expiresAt.isAfter(now);
    return hasCapacity && isNotExpired;
  }

  public void use() {
    usedCount++;
  }

  public Long getId() {
    return id;
  }

  public int getUsedCount() {
    return usedCount;
  }
}
