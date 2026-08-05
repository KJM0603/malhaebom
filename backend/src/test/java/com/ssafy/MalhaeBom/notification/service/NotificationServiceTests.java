package com.ssafy.MalhaeBom.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.notification.domain.Notification;
import com.ssafy.MalhaeBom.notification.repository.NotificationRepository;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.domain.UserRole;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTests {

  @Mock private CurrentUserIdProvider currentUserIdProvider;
  @Mock private UserRepository userRepository;
  @Mock private NotificationRepository notificationRepository;

  private NotificationService service;

  @BeforeEach
  void setUp() {
    service = new NotificationService(currentUserIdProvider, userRepository, notificationRepository);
  }

  @Test
  void returnsUnreadCountForCurrentTeacher() {
    authenticateTeacher(10L);
    when(notificationRepository.countByRecipientUserIdAndReadFalse(10L)).thenReturn(3L);

    assertThat(service.getUnreadCount().count()).isEqualTo(3L);
  }

  @Test
  void marksOnlyCurrentTeachersNotificationAsRead() {
    authenticateTeacher(10L);
    Notification notification = new Notification("HELP_REQUEST", 1L, "호출", 10L);
    when(notificationRepository.findByIdAndRecipientUserId(5L, 10L))
        .thenReturn(Optional.of(notification));

    assertThat(service.markRead(5L).read()).isTrue();
    verify(notificationRepository).findByIdAndRecipientUserId(5L, 10L);
  }

  @Test
  void hidesOtherUsersNotification() {
    authenticateTeacher(10L);
    when(notificationRepository.findByIdAndRecipientUserId(5L, 10L))
        .thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.markRead(5L))
        .isInstanceOfSatisfying(
            BusinessException.class,
            exception ->
                assertThat(exception.errorCode()).isEqualTo(ErrorCode.RESOURCE_NOT_FOUND));
  }

  private void authenticateTeacher(Long id) {
    User teacher = new User(id, id + 1_000L, "teacher@example.com");
    teacher.completeOnboarding("테스트 교사", 1, UserRole.ROLE_TEACHER);
    when(currentUserIdProvider.currentUserId()).thenReturn(id);
    when(userRepository.findById(id)).thenReturn(Optional.of(teacher));
  }
}
