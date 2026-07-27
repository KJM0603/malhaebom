package com.ssafy.MalhaeBom.onboarding.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.onboarding.domain.TeacherInviteCode;
import com.ssafy.MalhaeBom.onboarding.dto.OnboardingRequest;
import com.ssafy.MalhaeBom.onboarding.dto.OnboardingRole;
import com.ssafy.MalhaeBom.onboarding.dto.OnboardingStatusResponse;
import com.ssafy.MalhaeBom.onboarding.repository.TeacherInviteCodeRepository;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class OnboardingServiceTests {

    @Autowired private UserRepository userRepository;
    @Autowired private TeacherInviteCodeRepository teacherInviteCodeRepository;
    @Autowired private OnboardingService onboardingService;

    @BeforeEach
    void setUp() {
        teacherInviteCodeRepository.deleteAll();
        userRepository.deleteAll();
        userRepository.save(new User(1L, 1001L, "student@example.com"));
    }

    @Test
    void studentCanCompleteWithoutTeacherCode() {
        OnboardingStatusResponse response = onboardingService.complete(
                1L, new OnboardingRequest("홍길동", 3, OnboardingRole.STUDENT, null));

        assertThat(response.completed()).isTrue();
        assertThat(response.realName()).isEqualTo("홍길동");
        assertThat(response.profileImageId()).isEqualTo(3);
        assertThat(response.role()).isEqualTo(OnboardingRole.STUDENT);
    }

    @Test
    void teacherUsesValidFiveCharacterInviteCode() {
        LocalDateTime now = LocalDateTime.now();
        TeacherInviteCode code = teacherInviteCodeRepository.save(
                new TeacherInviteCode(1L, "TCH01", "학교", 1, now.minusDays(1), now.plusDays(1)));

        OnboardingStatusResponse response = onboardingService.complete(
                1L, new OnboardingRequest("김교사", 8, OnboardingRole.TEACHER, "TCH01"));

        assertThat(response.role()).isEqualTo(OnboardingRole.TEACHER);
        assertThat(teacherInviteCodeRepository.findById(code.getId()).orElseThrow().getUsedCount())
                .isEqualTo(1);
    }

    @Test
    void expiredTeacherCodeIsRejected() {
        LocalDateTime now = LocalDateTime.now();
        teacherInviteCodeRepository.save(
                new TeacherInviteCode(1L, "OLD01", "학교", 10, now.minusDays(2), now.minusDays(1)));

        assertThatThrownBy(() -> onboardingService.complete(
                        1L,
                        new OnboardingRequest("김교사", 1, OnboardingRole.TEACHER, "OLD01")))
                .isInstanceOfSatisfying(BusinessException.class, exception ->
                        assertThat(exception.errorCode())
                                .isEqualTo(ErrorCode.INVALID_TEACHER_INVITE_CODE));
    }

    @Test
    void exhaustedTeacherCodeIsRejected() {
        LocalDateTime now = LocalDateTime.now();
        TeacherInviteCode code = new TeacherInviteCode(
                1L, "MAX01", "학교", 1, now.minusDays(1), now.plusDays(1));
        code.use();
        teacherInviteCodeRepository.save(code);

        assertThatThrownBy(() -> onboardingService.complete(
                        1L,
                        new OnboardingRequest("김교사", 1, OnboardingRole.TEACHER, "MAX01")))
                .isInstanceOfSatisfying(BusinessException.class, exception ->
                        assertThat(exception.errorCode())
                                .isEqualTo(ErrorCode.INVALID_TEACHER_INVITE_CODE));
    }

    @Test
    void completedOnboardingCannotBeSubmittedAgain() {
        onboardingService.complete(
                1L, new OnboardingRequest("홍길동", 3, OnboardingRole.STUDENT, null));

        assertThatThrownBy(() -> onboardingService.complete(
                        1L,
                        new OnboardingRequest("홍길동", 4, OnboardingRole.STUDENT, null)))
                .isInstanceOfSatisfying(BusinessException.class, exception ->
                        assertThat(exception.errorCode())
                                .isEqualTo(ErrorCode.ONBOARDING_ALREADY_COMPLETED));
    }
}
