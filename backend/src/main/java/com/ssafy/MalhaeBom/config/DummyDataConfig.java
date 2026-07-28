package com.ssafy.MalhaeBom.config;

import com.ssafy.MalhaeBom.onboarding.domain.TeacherInviteCode;
import com.ssafy.MalhaeBom.onboarding.repository.TeacherInviteCodeRepository;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import java.time.LocalDateTime;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(name = "app.dummy-auth.seed-data", havingValue = "true", matchIfMissing = true)
public class DummyDataConfig {

    @Bean
    ApplicationRunner seedOnboardingDummyData(
            UserRepository userRepository,
            TeacherInviteCodeRepository teacherInviteCodeRepository) {
        return args -> {
            if (!userRepository.existsById(1L)) {
                userRepository.save(new User(1L, 9_000_000_001L, "dummy@example.com"));
            }
            if (!userRepository.existsById(2L)) {
                userRepository.save(new User(2L, 9_000_000_002L, "dummy-student@example.com"));
            }
            if (!teacherInviteCodeRepository.existsByCode("TCH01")) {
                LocalDateTime now = LocalDateTime.now();
                teacherInviteCodeRepository.save(new TeacherInviteCode(
                        9_000_001L, "TCH01", "더미 초등학교", 100, now, now.plusYears(1)));
            }
        };
    }
}
