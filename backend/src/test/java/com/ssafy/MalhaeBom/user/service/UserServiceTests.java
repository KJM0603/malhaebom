package com.ssafy.MalhaeBom.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.dto.ProfileImageUpdateRequest;
import com.ssafy.MalhaeBom.user.dto.ProfileImageUpdateResponse;
import com.ssafy.MalhaeBom.user.dto.WithdrawalResponse;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class UserServiceTests {

  private static final Long USER_ID = 1L;
  private static final Instant NOW = Instant.parse("2026-07-28T06:30:00Z");
  private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");

  @Mock private UserRepository userRepository;

  private UserService userService;

  @BeforeEach
  void setUp() {
    userService = new UserService(userRepository, Clock.fixed(NOW, ZONE));
  }

  @Test
  void updatesProfileImageImmediately() {
    User user = user();
    when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));

    ProfileImageUpdateResponse response =
        userService.updateProfileImage(USER_ID, new ProfileImageUpdateRequest(8));

    assertThat(response.userId()).isEqualTo(USER_ID);
    assertThat(response.profileImageId()).isEqualTo(8);
    assertThat(user.getProfileImageId()).isEqualTo(8);
  }

  @Test
  void withdrawsAccountAtCurrentTime() {
    User user = user();
    when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));

    WithdrawalResponse response = userService.withdraw(USER_ID);

    assertThat(response.withdrawnAt()).isEqualTo(LocalDateTime.ofInstant(NOW, ZONE));
    assertThat(user.isWithdrawn()).isTrue();
    assertThat(user.getKakaoId()).isNull();
  }

  @Test
  void rejectsAlreadyWithdrawnAccount() {
    User user = user();
    user.withdraw(LocalDateTime.ofInstant(NOW, ZONE));
    when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));

    assertThatThrownBy(
            () -> userService.updateProfileImage(USER_ID, new ProfileImageUpdateRequest(2)))
        .isInstanceOfSatisfying(
            BusinessException.class,
            exception -> assertThat(exception.errorCode()).isEqualTo(ErrorCode.ACCOUNT_WITHDRAWN));
  }

  private User user() {
    User user = new User(USER_ID, 100L, "user@example.com");
    user.updateProfileImage(1);
    return user;
  }
}
