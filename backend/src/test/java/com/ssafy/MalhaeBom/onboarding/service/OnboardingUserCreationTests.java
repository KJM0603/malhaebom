package com.ssafy.MalhaeBom.onboarding.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.auth.CurrentUserIdentity;
import com.ssafy.MalhaeBom.onboarding.dto.OnboardingRequest;
import com.ssafy.MalhaeBom.onboarding.dto.OnboardingRole;
import com.ssafy.MalhaeBom.onboarding.dto.OnboardingStatusResponse;
import com.ssafy.MalhaeBom.onboarding.repository.TeacherInviteCodeRepository;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import java.time.Clock;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class OnboardingUserCreationTests {

  private static final CurrentUserIdentity CURRENT_USER =
      new CurrentUserIdentity(1L, 9_000_000_001L, "user@example.com");

  @Mock private UserRepository userRepository;
  @Mock private TeacherInviteCodeRepository teacherInviteCodeRepository;

  private OnboardingService onboardingService;

  @BeforeEach
  void setUp() {
    onboardingService =
        new OnboardingService(userRepository, teacherInviteCodeRepository, Clock.systemUTC());
  }

  @Test
  void statusCheckDoesNotCreateUserBeforeOnboarding() {
    when(userRepository.findById(CURRENT_USER.userId())).thenReturn(Optional.empty());

    OnboardingStatusResponse response = onboardingService.getStatus(CURRENT_USER.userId());

    assertThat(response.completed()).isFalse();
    verify(userRepository, never()).save(any());
  }

  @Test
  void completingOnboardingCreatesUserWithOAuthIdentity() {
    when(userRepository.findById(CURRENT_USER.userId())).thenReturn(Optional.empty());
    when(userRepository.save(any(User.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    OnboardingStatusResponse response =
        onboardingService.complete(
            CURRENT_USER, new OnboardingRequest("홍길동", 3, OnboardingRole.STUDENT, null));

    assertThat(response.completed()).isTrue();
    verify(userRepository)
        .save(
            org.mockito.ArgumentMatchers.argThat(
                user ->
                    user.getId().equals(CURRENT_USER.userId())
                        && user.getKakaoId().equals(CURRENT_USER.kakaoId())
                        && user.getEmail().equals(CURRENT_USER.email())
                        && user.getRealName().equals("홍길동")
                        && user.getProfileImageId().equals(3)));
  }
}
