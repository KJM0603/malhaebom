package com.ssafy.MalhaeBom.support.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.debate.domain.DebateRoom;
import com.ssafy.MalhaeBom.debate.domain.DebateRoomRole;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRoleRepository;
import com.ssafy.MalhaeBom.group.domain.LearningGroup;
import com.ssafy.MalhaeBom.notification.domain.Notification;
import com.ssafy.MalhaeBom.notification.dto.HelpRequestNotificationEvent;
import com.ssafy.MalhaeBom.notification.repository.NotificationRepository;
import com.ssafy.MalhaeBom.support.domain.HelpRequestLog;
import com.ssafy.MalhaeBom.support.dto.CreateHelpRequest;
import com.ssafy.MalhaeBom.support.repository.HelpRequestLogRepository;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.domain.UserRole;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

@ExtendWith(MockitoExtension.class)
class HelpRequestServiceTests {

  @Mock private CurrentUserIdProvider currentUserIdProvider;
  @Mock private UserRepository userRepository;
  @Mock private DebateRoomRepository debateRoomRepository;
  @Mock private DebateRoomRoleRepository debateRoomRoleRepository;
  @Mock private HelpRequestLogRepository helpRequestLogRepository;
  @Mock private NotificationRepository notificationRepository;
  @Mock private ApplicationEventPublisher eventPublisher;

  private HelpRequestService service;

  @BeforeEach
  void setUp() {
    service =
        new HelpRequestService(
            currentUserIdProvider,
            userRepository,
            debateRoomRepository,
            debateRoomRoleRepository,
            helpRequestLogRepository,
            notificationRepository,
            eventPublisher);
  }

  @Test
  void createsRequestForDebateGroupOwnerAndNotification() {
    User student = user(20L, UserRole.ROLE_STUDENT);
    DebateRoom room = mock(DebateRoom.class);
    LearningGroup group = mock(LearningGroup.class);
    when(currentUserIdProvider.currentUserId()).thenReturn(20L);
    when(userRepository.findById(20L)).thenReturn(Optional.of(student));
    when(debateRoomRepository.findById(7L)).thenReturn(Optional.of(room));
    when(debateRoomRoleRepository.findByUserIdAndDebateRoomId(20L, 7L))
        .thenReturn(Optional.of(mock(DebateRoomRole.class)));
    when(room.getGroup()).thenReturn(group);
    when(room.getRoomName()).thenReturn("토론방");
    when(group.getOwnerUserId()).thenReturn(10L);
    when(helpRequestLogRepository.save(any(HelpRequestLog.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(notificationRepository.save(any(Notification.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    var response = service.create(7L, new CreateHelpRequest("OTHER", " 도와주세요 "));

    assertThat(response.targetTeacherUserId()).isEqualTo(10L);
    assertThat(response.etcText()).isEqualTo("도와주세요");
    ArgumentCaptor<Notification> notificationCaptor = ArgumentCaptor.forClass(Notification.class);
    verify(notificationRepository).save(notificationCaptor.capture());
    assertThat(notificationCaptor.getValue().getRecipientUserId()).isEqualTo(10L);
    assertThat(notificationCaptor.getValue().getType()).isEqualTo("HELP_REQUEST");
    verify(eventPublisher).publishEvent(any(HelpRequestNotificationEvent.class));
  }

  @Test
  void rejectsStudentWhoDoesNotParticipateInDebate() {
    User student = user(20L, UserRole.ROLE_STUDENT);
    when(currentUserIdProvider.currentUserId()).thenReturn(20L);
    when(userRepository.findById(20L)).thenReturn(Optional.of(student));
    when(debateRoomRepository.findById(7L)).thenReturn(Optional.of(mock(DebateRoom.class)));
    when(debateRoomRoleRepository.findByUserIdAndDebateRoomId(20L, 7L))
        .thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.create(7L, new CreateHelpRequest("OTHER", null)))
        .isInstanceOfSatisfying(
            BusinessException.class,
            exception -> assertThat(exception.errorCode()).isEqualTo(ErrorCode.FORBIDDEN));
    verify(helpRequestLogRepository, never()).save(any());
  }

  private User user(Long id, UserRole role) {
    User user = new User(id, id + 1_000L, "user-" + id + "@example.com");
    user.completeOnboarding("테스트 학생", 1, role);
    return user;
  }
}
