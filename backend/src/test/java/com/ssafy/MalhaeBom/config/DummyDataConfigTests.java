package com.ssafy.MalhaeBom.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.onboarding.repository.TeacherInviteCodeRepository;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.domain.UserRole;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DummyDataConfigTests {

  @Mock private TeacherInviteCodeRepository teacherInviteCodeRepository;
  @Mock private UserRepository userRepository;

  @Test
  void seedsCompletedTeacherAndStudentUsers() throws Exception {
    when(teacherInviteCodeRepository.existsByCode("TCH01")).thenReturn(true);
    when(userRepository.findById(1L)).thenReturn(Optional.empty());
    when(userRepository.findById(2L)).thenReturn(Optional.empty());

    new DummyDataConfig()
        .seedOnboardingDummyData(teacherInviteCodeRepository, userRepository)
        .run(null);

    ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
    verify(userRepository, org.mockito.Mockito.times(2)).save(captor.capture());
    assertThat(captor.getAllValues())
        .extracting(User::getId, User::getRole, User::isOnboardingCompleted)
        .containsExactly(
            org.assertj.core.groups.Tuple.tuple(1L, UserRole.ROLE_TEACHER, true),
            org.assertj.core.groups.Tuple.tuple(2L, UserRole.ROLE_STUDENT, true));
  }

  @Test
  void doesNotOverwriteAlreadyCompletedDummyUser() throws Exception {
    User teacher = new User(1L, 9_000_000_001L, "teacher@example.com");
    teacher.completeOnboarding("기존 교사", 8, UserRole.ROLE_TEACHER);
    User student = new User(2L, 9_000_000_002L, "student@example.com");
    student.completeOnboarding("기존 학생", 7, UserRole.ROLE_STUDENT);
    when(teacherInviteCodeRepository.existsByCode("TCH01")).thenReturn(true);
    when(userRepository.findById(1L)).thenReturn(Optional.of(teacher));
    when(userRepository.findById(2L)).thenReturn(Optional.of(student));

    new DummyDataConfig()
        .seedOnboardingDummyData(teacherInviteCodeRepository, userRepository)
        .run(null);

    verify(userRepository, never()).save(any());
    assertThat(teacher.getRealName()).isEqualTo("기존 교사");
    assertThat(student.getRealName()).isEqualTo("기존 학생");
  }
}
