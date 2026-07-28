package com.ssafy.MalhaeBom.onboarding.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.onboarding.repository.TeacherInviteCodeRepository;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class OnboardingWithdrawnUserTests {

  @Mock private UserRepository userRepository;
  @Mock private TeacherInviteCodeRepository teacherInviteCodeRepository;

  @Test
  void withdrawnUserCannotAccessOnboarding() {
    User user = new User(1L, 100L, "user@example.com");
    user.withdraw(LocalDateTime.of(2026, 7, 28, 15, 30));
    when(userRepository.findById(1L)).thenReturn(Optional.of(user));
    OnboardingService onboardingService =
        new OnboardingService(userRepository, teacherInviteCodeRepository, Clock.systemUTC());

    assertThatThrownBy(() -> onboardingService.getStatus(1L))
        .isInstanceOfSatisfying(
            BusinessException.class,
            exception -> assertThat(exception.errorCode()).isEqualTo(ErrorCode.ACCOUNT_WITHDRAWN));
  }
}
