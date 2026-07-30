package com.ssafy.MalhaeBom.config;

import com.ssafy.MalhaeBom.onboarding.domain.TeacherInviteCode;
import com.ssafy.MalhaeBom.onboarding.repository.TeacherInviteCodeRepository;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.domain.UserRole;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import java.time.LocalDateTime;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(
    name = "app.dummy-auth.seed-data",
    havingValue = "true",
    matchIfMissing = true)
public class DummyDataConfig {

  @Bean
  ApplicationRunner seedOnboardingDummyData(
      TeacherInviteCodeRepository teacherInviteCodeRepository, UserRepository userRepository) {
    return args -> {
      if (!teacherInviteCodeRepository.existsByCode("TCH01")) {
        LocalDateTime now = LocalDateTime.now();
        teacherInviteCodeRepository.save(
            new TeacherInviteCode(9_000_001L, "TCH01", "더미 초등학교", 100, now, now.plusYears(1)));
      }
      seedCompletedUser(userRepository, 1L, "개발 교사", 1, UserRole.ROLE_TEACHER);
      seedCompletedUser(userRepository, 2L, "개발 학생", 2, UserRole.ROLE_STUDENT);
    };
  }

  private void seedCompletedUser(
      UserRepository userRepository,
      Long userId,
      String realName,
      Integer profileImageId,
      UserRole role) {
    User user =
        userRepository
            .findById(userId)
            .orElseGet(
                () ->
                    new User(
                        userId,
                        9_000_000_000L + userId,
                        "dummy-" + userId + "@example.com"));
    if (!user.isOnboardingCompleted()) {
      user.completeOnboarding(realName, profileImageId, role);
      userRepository.save(user);
    }
  }
}
