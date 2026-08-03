package com.ssafy.MalhaeBom.support.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.debate.domain.DebateRoom;
import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomSessionRepository;
import com.ssafy.MalhaeBom.group.domain.LearningGroup;
import com.ssafy.MalhaeBom.livekit.LiveKitRoomAccessService;
import com.ssafy.MalhaeBom.livekit.dto.LiveKitTokenResponse;
import com.ssafy.MalhaeBom.notification.domain.Notification;
import com.ssafy.MalhaeBom.notification.repository.NotificationRepository;
import com.ssafy.MalhaeBom.support.domain.HelpRequestLog;
import com.ssafy.MalhaeBom.support.repository.HelpRequestLogRepository;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.domain.UserRole;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class HelpRequestEnterServiceTests {

  @Mock private CurrentUserIdProvider currentUserIdProvider;
  @Mock private UserRepository userRepository;
  @Mock private HelpRequestLogRepository helpRequestLogRepository;
  @Mock private DebateRoomSessionRepository sessionRepository;
  @Mock private NotificationRepository notificationRepository;
  @Mock private LiveKitRoomAccessService liveKitRoomAccessService;

  private HelpRequestEnterService service;

  @BeforeEach
  void setUp() {
    service =
        new HelpRequestEnterService(
            currentUserIdProvider,
            userRepository,
            helpRequestLogRepository,
            sessionRepository,
            notificationRepository,
            liveKitRoomAccessService);
  }

  @Test
  void issuesTokenAndMarksNotificationReadForOwningTeacher() {
    HelpRequestLog helpRequest = helpRequest(5L, room(7L, 10L, null), 20L);
    DebateRoomSession session = mock(DebateRoomSession.class);
    Notification notification =
        new Notification("HELP_REQUEST", 5L, "학생이 교사를 호출했습니다.", 10L);
    LiveKitTokenResponse token =
        new LiveKitTokenResponse("ws://livekit", "jwt", "debate-7", "user-10", 3600L);
    signedInTeacher(10L);
    when(helpRequestLogRepository.findById(5L)).thenReturn(Optional.of(helpRequest));
    when(sessionRepository.findById(7L)).thenReturn(Optional.of(session));
    when(session.getStatus()).thenReturn(DebateRoomSession.STATUS_IN_PROGRESS);
    when(liveKitRoomAccessService.issueToken(7L)).thenReturn(token);
    when(notificationRepository.findFirstByRecipientUserIdAndTypeAndReferenceIdOrderByIdDesc(
            10L, "HELP_REQUEST", 5L))
        .thenReturn(Optional.of(notification));

    var response = service.enter(5L);

    assertThat(response.debateRoomId()).isEqualTo(7L);
    assertThat(response.roomStatus()).isEqualTo(DebateRoomSession.STATUS_IN_PROGRESS);
    assertThat(response.enterable()).isTrue();
    assertThat(response.blockedReason()).isNull();
    assertThat(response.livekit()).isEqualTo(token);
    assertThat(notification.isRead()).isTrue();
  }

  @Test
  void blocksEntryWithoutTokenWhenDebateAlreadyFinished() {
    HelpRequestLog helpRequest = helpRequest(5L, room(7L, 10L, null), 20L);
    DebateRoomSession session = mock(DebateRoomSession.class);
    signedInTeacher(10L);
    when(helpRequestLogRepository.findById(5L)).thenReturn(Optional.of(helpRequest));
    when(sessionRepository.findById(7L)).thenReturn(Optional.of(session));
    when(session.getStatus()).thenReturn(DebateRoomSession.STATUS_FINISHED);
    when(notificationRepository.findFirstByRecipientUserIdAndTypeAndReferenceIdOrderByIdDesc(
            10L, "HELP_REQUEST", 5L))
        .thenReturn(Optional.empty());

    var response = service.enter(5L);

    assertThat(response.enterable()).isFalse();
    assertThat(response.blockedReason()).isEqualTo("이미 종료된 토론입니다.");
    assertThat(response.livekit()).isNull();
    assertThat(response.notificationId()).isNull();
    verify(liveKitRoomAccessService, never()).issueToken(any());
  }

  @Test
  void blocksEntryWhenWaitingRoomSessionIsMissing() {
    HelpRequestLog helpRequest = helpRequest(5L, room(7L, 10L, null), 20L);
    signedInTeacher(10L);
    when(helpRequestLogRepository.findById(5L)).thenReturn(Optional.of(helpRequest));
    when(sessionRepository.findById(7L)).thenReturn(Optional.empty());
    when(notificationRepository.findFirstByRecipientUserIdAndTypeAndReferenceIdOrderByIdDesc(
            10L, "HELP_REQUEST", 5L))
        .thenReturn(Optional.empty());

    var response = service.enter(5L);

    assertThat(response.roomStatus()).isEqualTo("NOT_STARTED");
    assertThat(response.enterable()).isFalse();
    verify(liveKitRoomAccessService, never()).issueToken(any());
  }

  @Test
  void blocksEntryWhenRoomIsSoftDeleted() {
    HelpRequestLog helpRequest =
        helpRequest(5L, room(7L, 10L, LocalDateTime.of(2026, 8, 3, 10, 0)), 20L);
    signedInTeacher(10L);
    when(helpRequestLogRepository.findById(5L)).thenReturn(Optional.of(helpRequest));
    when(notificationRepository.findFirstByRecipientUserIdAndTypeAndReferenceIdOrderByIdDesc(
            10L, "HELP_REQUEST", 5L))
        .thenReturn(Optional.empty());

    var response = service.enter(5L);

    assertThat(response.roomStatus()).isEqualTo("DELETED");
    assertThat(response.enterable()).isFalse();
    verify(liveKitRoomAccessService, never()).issueToken(any());
  }

  @Test
  void rejectsTeacherWhoDoesNotOwnTheGroup() {
    HelpRequestLog helpRequest = helpRequest(5L, room(7L, 99L, null), 20L);
    signedInTeacher(10L);
    when(helpRequestLogRepository.findById(5L)).thenReturn(Optional.of(helpRequest));

    assertThatThrownBy(() -> service.enter(5L))
        .isInstanceOfSatisfying(
            BusinessException.class,
            exception -> assertThat(exception.errorCode()).isEqualTo(ErrorCode.FORBIDDEN));
    verify(liveKitRoomAccessService, never()).issueToken(any());
  }

  @Test
  void rejectsStudentCaller() {
    User student = user(20L, UserRole.ROLE_STUDENT);
    when(currentUserIdProvider.currentUserId()).thenReturn(20L);
    when(userRepository.findById(20L)).thenReturn(Optional.of(student));

    assertThatThrownBy(() -> service.enter(5L))
        .isInstanceOfSatisfying(
            BusinessException.class,
            exception -> assertThat(exception.errorCode()).isEqualTo(ErrorCode.FORBIDDEN));
    verify(helpRequestLogRepository, never()).findById(any());
  }

  private void signedInTeacher(Long teacherId) {
    when(currentUserIdProvider.currentUserId()).thenReturn(teacherId);
    when(userRepository.findById(teacherId))
        .thenReturn(Optional.of(user(teacherId, UserRole.ROLE_TEACHER)));
  }

  /** 응답 조립에 쓰이는 필드는 테스트마다 일부만 읽히므로 stub을 lenient로 둔다. */
  private DebateRoom room(Long roomId, Long ownerUserId, LocalDateTime deletedAt) {
    DebateRoom room = mock(DebateRoom.class, withSettings().lenient());
    LearningGroup group = mock(LearningGroup.class, withSettings().lenient());
    when(room.getGroup()).thenReturn(group);
    when(group.getOwnerUserId()).thenReturn(ownerUserId);
    when(room.getId()).thenReturn(roomId);
    when(room.getDeletedAt()).thenReturn(deletedAt);
    return room;
  }

  private HelpRequestLog helpRequest(Long requestId, DebateRoom room, Long requesterUserId) {
    HelpRequestLog helpRequest = mock(HelpRequestLog.class, withSettings().lenient());
    when(helpRequest.getId()).thenReturn(requestId);
    when(helpRequest.getDebateRoom()).thenReturn(room);
    when(helpRequest.getRequesterUserId()).thenReturn(requesterUserId);
    when(helpRequest.getRequester()).thenReturn(user(requesterUserId, UserRole.ROLE_STUDENT));
    return helpRequest;
  }

  private User user(Long id, UserRole role) {
    User user = new User(id, id + 1_000L, "user-" + id + "@example.com");
    user.completeOnboarding(role == UserRole.ROLE_TEACHER ? "테스트 교사" : "테스트 학생", 1, role);
    return user;
  }
}
