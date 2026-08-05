package com.ssafy.MalhaeBom.onboarding.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.MalhaeBom.auth.CurrentUserIdentity;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.config.TestRedisRepositoryConfig;
import com.ssafy.MalhaeBom.onboarding.domain.TeacherInviteCode;
import com.ssafy.MalhaeBom.onboarding.dto.OnboardingRequest;
import com.ssafy.MalhaeBom.onboarding.dto.OnboardingRole;
import com.ssafy.MalhaeBom.onboarding.dto.OnboardingStatusResponse;
import com.ssafy.MalhaeBom.onboarding.dto.OnboardingStatusRole;
import com.ssafy.MalhaeBom.onboarding.repository.TeacherInviteCodeRepository;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.domain.UserRole;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
@Import(TestRedisRepositoryConfig.class)
class OnboardingServiceTests {

  private static final long TEST_USER_ID = 980000001L;
  private static final CurrentUserIdentity TEST_USER =
      new CurrentUserIdentity(TEST_USER_ID, 980000002L, "onboarding-test@example.com");

  @Autowired private UserRepository userRepository;
  @Autowired private TeacherInviteCodeRepository teacherInviteCodeRepository;
  @Autowired private OnboardingService onboardingService;

  @Test
  void studentCanCompleteWithoutTeacherCode() {
    OnboardingStatusResponse response =
        onboardingService.complete(
            TEST_USER, new OnboardingRequest("홍길동", 3, OnboardingRole.STUDENT, null));

    assertThat(response.completed()).isTrue();
    assertThat(response.realName()).isEqualTo("홍길동");
    assertThat(response.profileImageId()).isEqualTo(3);
    assertThat(response.role()).isEqualTo(OnboardingStatusRole.STUDENT);
    assertThat(userRepository.findById(TEST_USER_ID)).isPresent();
  }

  @Test
  void loginDoesNotCreateUserBeforeOnboardingCompletion() {
    OnboardingStatusResponse response = onboardingService.getStatus(TEST_USER_ID);

    assertThat(response.completed()).isFalse();
    assertThat(userRepository.findById(TEST_USER_ID)).isEmpty();
  }

  @Test
  void oauthCreatedUserCanCompleteOnboarding() {
    userRepository.save(new User(TEST_USER_ID, TEST_USER.kakaoId(), TEST_USER.email()));

    OnboardingStatusResponse response =
        onboardingService.complete(
            TEST_USER, new OnboardingRequest("홍길동", 3, OnboardingRole.STUDENT, null));

    assertThat(response.completed()).isTrue();
    assertThat(userRepository.findById(TEST_USER_ID).orElseThrow().getRole())
        .isEqualTo(UserRole.ROLE_STUDENT);
  }

  @Test
  void teacherUsesValidFiveCharacterInviteCode() {
    LocalDateTime now = LocalDateTime.now();
    TeacherInviteCode code =
        teacherInviteCodeRepository.save(
            new TeacherInviteCode(980000001L, "TST01", "학교", 1, now.minusDays(1), now.plusDays(1)));

    OnboardingStatusResponse response =
        onboardingService.complete(
            TEST_USER, new OnboardingRequest("김교사", 8, OnboardingRole.TEACHER, "TST01"));

    assertThat(response.role()).isEqualTo(OnboardingStatusRole.TEACHER);
    assertThat(teacherInviteCodeRepository.findById(code.getId()).orElseThrow().getUsedCount())
        .isEqualTo(1);
  }

  @Test
  void expiredTeacherCodeIsRejected() {
    LocalDateTime now = LocalDateTime.now();
    teacherInviteCodeRepository.save(
        new TeacherInviteCode(980000002L, "OLD01", "학교", 10, now.minusDays(2), now.minusDays(1)));

    assertThatThrownBy(
            () ->
                onboardingService.complete(
                    TEST_USER, new OnboardingRequest("김교사", 1, OnboardingRole.TEACHER, "OLD01")))
        .isInstanceOfSatisfying(
            BusinessException.class,
            exception ->
                assertThat(exception.errorCode()).isEqualTo(ErrorCode.INVALID_TEACHER_INVITE_CODE));
  }

  @Test
  void exhaustedTeacherCodeIsRejected() {
    LocalDateTime now = LocalDateTime.now();
    TeacherInviteCode code =
        new TeacherInviteCode(980000003L, "MAX01", "학교", 1, now.minusDays(1), now.plusDays(1));
    code.use();
    teacherInviteCodeRepository.save(code);

    assertThatThrownBy(
            () ->
                onboardingService.complete(
                    TEST_USER, new OnboardingRequest("김교사", 1, OnboardingRole.TEACHER, "MAX01")))
        .isInstanceOfSatisfying(
            BusinessException.class,
            exception ->
                assertThat(exception.errorCode()).isEqualTo(ErrorCode.INVALID_TEACHER_INVITE_CODE));
  }

  @Test
  void completedOnboardingCannotBeSubmittedAgain() {
    onboardingService.complete(
        TEST_USER, new OnboardingRequest("홍길동", 3, OnboardingRole.STUDENT, null));

    assertThatThrownBy(
            () ->
                onboardingService.complete(
                    TEST_USER, new OnboardingRequest("홍길동", 4, OnboardingRole.STUDENT, null)))
        .isInstanceOfSatisfying(
            BusinessException.class,
            exception ->
                assertThat(exception.errorCode())
                    .isEqualTo(ErrorCode.ONBOARDING_ALREADY_COMPLETED));
  }

  @Test
  void adminRoleIsReturnedOnlyByStatusResponse() {
    User admin = new User(TEST_USER_ID, TEST_USER.kakaoId(), TEST_USER.email());
    admin.completeOnboarding("관리자", 1, UserRole.ROLE_ADMIN);
    userRepository.save(admin);

    OnboardingStatusResponse response = onboardingService.getStatus(TEST_USER_ID);

    assertThat(response.completed()).isTrue();
    assertThat(response.role()).isEqualTo(OnboardingStatusRole.ADMIN);
  }
}
