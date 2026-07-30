package com.ssafy.MalhaeBom.user.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.Objects;
import org.hibernate.annotations.ColumnDefault;

@Entity
@Table(
    name = "users",
    uniqueConstraints = @jakarta.persistence.UniqueConstraint(name = "uq_users_kakao_id", columnNames = "kakao_id"))
public class User {

  @Id
  @Column(name = "user_id")
  private Long id;

  @Column(name = "kakao_id")
  private Long kakaoId;

  @Convert(converter = UserRoleConverter.class)
  @Column(nullable = false)
  @ColumnDefault("'ROLE_NO_INFO'")
  private UserRole role = UserRole.ROLE_NO_INFO;

  @Column(name = "real_name")
  private String realName;

  @Column(nullable = false)
  private String email;

  @Column(name = "profile_image_id")
  private Integer profileImageId;

  @Column(name = "refresh_token_hash")
  private String refreshTokenHash;

  @Column(name = "refresh_token_expires_at", columnDefinition = "TIMESTAMP(0)")
  private LocalDateTime refreshTokenExpiresAt;

  @Column(name = "withdrawn_at", columnDefinition = "TIMESTAMP(0)")
  private LocalDateTime withdrawnAt;

  protected User() {}

  public User(Long id, Long kakaoId, String email) {
    this.id = id;
    this.kakaoId = kakaoId;
    this.email = email;
  }

  public boolean isOnboardingCompleted() {
    return realName != null && profileImageId != null && role != UserRole.ROLE_NO_INFO;
  }

  public void completeOnboarding(String realName, Integer profileImageId, UserRole role) {
    this.realName = realName;
    this.profileImageId = profileImageId;
    this.role = role;
  }

  public void updateProfileImage(Integer profileImageId) {
    this.profileImageId = profileImageId;
  }

  public void updateEmail(String email) {
    if (email != null && !email.isBlank()) {
      this.email = email.trim();
    }
  }

  public void withdraw(LocalDateTime withdrawnAt) {
    this.withdrawnAt = Objects.requireNonNull(withdrawnAt);
    disconnectKakaoIdentity();
    this.refreshTokenHash = null;
    this.refreshTokenExpiresAt = null;
  }

  public void disconnectKakaoIdentity() {
    this.kakaoId = null;
  }

  public void updateRefreshToken(String refreshTokenHash, LocalDateTime expiresAt) {
    this.refreshTokenHash = Objects.requireNonNull(refreshTokenHash);
    this.refreshTokenExpiresAt = Objects.requireNonNull(expiresAt);
  }

  public void clearRefreshToken() {
    this.refreshTokenHash = null;
    this.refreshTokenExpiresAt = null;
  }

  public boolean isWithdrawn() {
    return withdrawnAt != null;
  }

  public Long getId() {
    return id;
  }

  public UserRole getRole() {
    return role;
  }

  public String getRealName() {
    return realName;
  }

  public Integer getProfileImageId() {
    return profileImageId;
  }

  public Long getKakaoId() {
    return kakaoId;
  }

  public String getEmail() {
    return email;
  }

  public String getRefreshTokenHash() {
    return refreshTokenHash;
  }

  public LocalDateTime getRefreshTokenExpiresAt() {
    return refreshTokenExpiresAt;
  }

  public LocalDateTime getWithdrawnAt() {
    return withdrawnAt;
  }
}
