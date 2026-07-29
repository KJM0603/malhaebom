package com.ssafy.MalhaeBom.onboarding.service;

import com.ssafy.MalhaeBom.auth.CurrentUserIdentity;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.onboarding.domain.TeacherInviteCode;
import com.ssafy.MalhaeBom.onboarding.dto.OnboardingRequest;
import com.ssafy.MalhaeBom.onboarding.dto.OnboardingRole;
import com.ssafy.MalhaeBom.onboarding.dto.OnboardingStatusResponse;
import com.ssafy.MalhaeBom.onboarding.dto.OnboardingStatusRole;
import com.ssafy.MalhaeBom.onboarding.repository.TeacherInviteCodeRepository;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OnboardingService {

  private final UserRepository userRepository;
  private final TeacherInviteCodeRepository teacherInviteCodeRepository;
  private final Clock clock;

  @Autowired
  public OnboardingService(
      UserRepository userRepository, TeacherInviteCodeRepository teacherInviteCodeRepository) {
    this(userRepository, teacherInviteCodeRepository, Clock.systemDefaultZone());
  }

  OnboardingService(
      UserRepository userRepository,
      TeacherInviteCodeRepository teacherInviteCodeRepository,
      Clock clock) {
    this.userRepository = userRepository;
    this.teacherInviteCodeRepository = teacherInviteCodeRepository;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public OnboardingStatusResponse getStatus(Long userId) {
    return userRepository
        .findById(userId)
        .map(this::requireActive)
        .map(this::toStatus)
        .orElseGet(OnboardingStatusResponse::incomplete);
  }

  @Transactional(readOnly = true)
  public boolean isCompleted(Long userId) {
    return userRepository
        .findById(userId)
        .map(this::requireActive)
        .map(User::isOnboardingCompleted)
        .orElse(false);
  }

  @Transactional
  public OnboardingStatusResponse complete(
      CurrentUserIdentity currentUser, OnboardingRequest request) {
    User user =
        userRepository
            .findById(currentUser.userId())
            .map(this::requireNotOnboarded)
            .orElseGet(
                () ->
                    new User(currentUser.userId(), currentUser.kakaoId(), currentUser.email()));

    if (request.role() == OnboardingRole.TEACHER) {
      validateAndUseTeacherCode(request.teacherInviteCode());
    }

    user.completeOnboarding(
        request.realName().trim(), request.profileImageId(), request.role().toUserRole());
    return toStatus(userRepository.save(user));
  }

  private User requireNotOnboarded(User user) {
    requireActive(user);
    if (user.isOnboardingCompleted()) {
      throw new BusinessException(ErrorCode.ONBOARDING_ALREADY_COMPLETED);
    }
    return user;
  }

  private void validateAndUseTeacherCode(String code) {
    if (code == null || code.length() != 5) {
      throw new BusinessException(ErrorCode.INVALID_TEACHER_INVITE_CODE);
    }

    TeacherInviteCode inviteCode =
        teacherInviteCodeRepository
            .findByCode(code)
            .filter(candidate -> candidate.isUsableAt(LocalDateTime.now(clock)))
            .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_TEACHER_INVITE_CODE));
    inviteCode.use();
  }

  private User requireActive(User user) {
    if (user.isWithdrawn()) {
      throw new BusinessException(ErrorCode.ACCOUNT_WITHDRAWN);
    }
    return user;
  }

  private OnboardingStatusResponse toStatus(User user) {
    OnboardingStatusRole role =
        switch (user.getRole()) {
          case ROLE_STUDENT -> OnboardingStatusRole.STUDENT;
          case ROLE_TEACHER -> OnboardingStatusRole.TEACHER;
          case ROLE_ADMIN -> OnboardingStatusRole.ADMIN;
          case ROLE_NO_INFO -> null;
        };
    return new OnboardingStatusResponse(
        user.isOnboardingCompleted(), user.getRealName(), user.getProfileImageId(), role);
  }
}
