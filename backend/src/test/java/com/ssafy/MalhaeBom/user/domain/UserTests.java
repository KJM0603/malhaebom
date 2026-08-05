package com.ssafy.MalhaeBom.user.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class UserTests {

  @Test
  void updatesProfileImage() {
    User user = new User(1L, 100L, "user@example.com");

    user.updateProfileImage(3);

    assertThat(user.getProfileImageId()).isEqualTo(3);
  }

  @Test
  void marksUserAsWithdrawnAtRequestedTime() {
    User user = new User(1L, 100L, "user@example.com");
    LocalDateTime withdrawnAt = LocalDateTime.of(2026, 7, 28, 15, 30);

    assertThat(user.isWithdrawn()).isFalse();

    user.withdraw(withdrawnAt);

    assertThat(user.isWithdrawn()).isTrue();
    assertThat(user.getWithdrawnAt()).isEqualTo(withdrawnAt);
    assertThat(user.getKakaoId()).isNull();
    assertThat(user.getRefreshTokenHash()).isNull();
    assertThat(user.getRefreshTokenExpiresAt()).isNull();
  }
}
