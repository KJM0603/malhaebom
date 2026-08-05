package com.ssafy.MalhaeBom.debate.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.debate.domain.DebateRoom;
import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.dto.request.DebateRoomCreateReq;
import com.ssafy.MalhaeBom.debate.dto.request.DebateStepReq;
import com.ssafy.MalhaeBom.debate.dto.response.DebateRoomCommonRes;
import com.ssafy.MalhaeBom.debate.dto.response.DebateRoomDetailRes;
import com.ssafy.MalhaeBom.debate.dto.response.DebateRoomStateEventType;
import com.ssafy.MalhaeBom.debate.dto.response.WaitingRoomStateRes;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomSessionRepository;
import com.ssafy.MalhaeBom.group.domain.GroupMemberId;
import com.ssafy.MalhaeBom.group.domain.LearningGroup;
import com.ssafy.MalhaeBom.group.repository.GroupMemberRepository;
import com.ssafy.MalhaeBom.group.repository.LearningGroupRepository;
import com.ssafy.MalhaeBom.moderation.service.BannedWordFilter;
import com.ssafy.MalhaeBom.recording.RecorderSessionService;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.domain.UserRole;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.mockito.InOrder;

class DebateRoomServiceTests {

  private final CurrentUserIdProvider currentUserIdProvider = mock(CurrentUserIdProvider.class);
  private final UserRepository userRepository = mock(UserRepository.class);
  private final LearningGroupRepository groupRepository = mock(LearningGroupRepository.class);
  private final GroupMemberRepository groupMemberRepository = mock(GroupMemberRepository.class);
  private final DebateRoomRepository roomRepository = mock(DebateRoomRepository.class);
  private final DebateRoomSessionRepository sessionRepository =
      mock(DebateRoomSessionRepository.class);
  private final DebateStageDeadlineSynchronizer stageDeadlineSynchronizer =
      mock(DebateStageDeadlineSynchronizer.class);
  private final DebateMediaReconcileSynchronizer mediaReconcileSynchronizer =
      mock(DebateMediaReconcileSynchronizer.class);
  private final DebateRoomStatePublisher statePublisher = mock(DebateRoomStatePublisher.class);
  private final DebateRoomLockRegistry roomLockRegistry = spy(new DebateRoomLockRegistry());
  private final RecorderSessionService recorderSessionService = mock(RecorderSessionService.class);
  private final BannedWordFilter bannedWordFilter = mock(BannedWordFilter.class);
  private DebateRoomService service;

  @BeforeEach
  void setUp() {
    service =
        new DebateRoomService(
            currentUserIdProvider,
            userRepository,
            groupRepository,
            groupMemberRepository,
            roomRepository,
            sessionRepository,
            stageDeadlineSynchronizer,
            mediaReconcileSynchronizer,
            statePublisher,
            roomLockRegistry,
            recorderSessionService,
            bannedWordFilter);
  }

  @Test
  void rejectsRoomCreationWhenRoomNameContainsBannedWord() {
    User teacher = new User(1L, 1_001L, "teacher@example.com");
    teacher.completeOnboarding("교사", 1, UserRole.ROLE_TEACHER);
    DebateRoomCreateReq request = mock(DebateRoomCreateReq.class);
    when(request.getRoomName()).thenReturn("욕설 포함 방제목");
    when(currentUserIdProvider.currentUserId()).thenReturn(1L);
    when(userRepository.findById(1L)).thenReturn(Optional.of(teacher));
    when(bannedWordFilter.containsBannedWord("욕설 포함 방제목")).thenReturn(true);

    assertThatThrownBy(() -> service.createDebateRoom(request))
        .isInstanceOfSatisfying(
            BusinessException.class,
            exception ->
                assertThat(exception.errorCode())
                    .isEqualTo(ErrorCode.DEBATE_ROOM_NAME_BANNED_WORD));

    verify(roomRepository, never()).save(any());
    verify(sessionRepository, never()).save(any());
  }

  @Test
  void rejectsRoomCreationByUserOutsideTheGroup() {
    User teacher = new User(1L, 1_001L, "teacher@example.com");
    teacher.completeOnboarding("교사", 1, UserRole.ROLE_TEACHER);
    DebateRoomCreateReq request = mock(DebateRoomCreateReq.class);
    when(request.getGroupId()).thenReturn(30L);
    when(currentUserIdProvider.currentUserId()).thenReturn(1L);
    when(userRepository.findById(1L)).thenReturn(Optional.of(teacher));
    when(groupRepository.existsById(30L)).thenReturn(true);
    when(groupRepository.existsByGroupIdAndOwnerUserId(30L, 1L)).thenReturn(false);
    when(groupMemberRepository.existsById(new GroupMemberId(1L, 30L))).thenReturn(false);

    assertThatThrownBy(() -> service.createDebateRoom(request))
        .isInstanceOfSatisfying(
            BusinessException.class,
            exception -> assertThat(exception.errorCode()).isEqualTo(ErrorCode.FORBIDDEN));

    verify(roomRepository, never()).save(any());
    verify(sessionRepository, never()).save(any());
  }

  @Test
  void allowsGroupMemberStudentToCreateRoom() {
    User student = new User(2L, 1_002L, "student@example.com");
    student.completeOnboarding("학생", 1, UserRole.ROLE_STUDENT);
    DebateRoomCreateReq request = mock(DebateRoomCreateReq.class);
    DebateStepReq step = mock(DebateStepReq.class);
    when(step.getOrder()).thenReturn(1);
    when(step.getSide()).thenReturn("pro");
    when(step.getLabel()).thenReturn("입론");
    when(step.getSeconds()).thenReturn(120L);
    when(request.getGroupId()).thenReturn(30L);
    when(request.getRoomName()).thenReturn("학생 토론방");
    when(request.getDebateTopic()).thenReturn("주제");
    when(request.getDebateType()).thenReturn("minsa");
    when(request.getParticipantCount()).thenReturn(2);
    when(request.getSteps()).thenReturn(List.of(step));
    when(request.getPrepBetweenEnabled()).thenReturn(false);
    when(request.getPrepBetweenSeconds()).thenReturn(10L);
    when(request.getPrepFinalEnabled()).thenReturn(false);
    when(request.getPrepFinalSeconds()).thenReturn(30L);
    when(currentUserIdProvider.currentUserId()).thenReturn(2L);
    when(userRepository.findById(2L)).thenReturn(Optional.of(student));
    when(groupRepository.existsById(30L)).thenReturn(true);
    when(groupRepository.findById(30L))
        .thenReturn(Optional.of(new LearningGroup("ABC123", "그룹", "", 1L)));
    when(groupRepository.existsByGroupIdAndOwnerUserId(30L, 2L)).thenReturn(false);
    when(groupMemberRepository.existsById(new GroupMemberId(2L, 30L))).thenReturn(true);
    DebateRoom savedRoom = mock(DebateRoom.class);
    when(savedRoom.getId()).thenReturn(77L);
    when(roomRepository.save(any())).thenReturn(savedRoom);

    assertThat(service.createDebateRoom(request).getDebateRoomId()).isEqualTo(77L);

    verify(roomRepository).save(any());
    verify(sessionRepository).save(any());
  }

  @Test
  void exposesTheDebateProgressStatusInTheRoomList() {
    DebateRoom runningRoom = mock(DebateRoom.class);
    when(runningRoom.getId()).thenReturn(1L);
    when(runningRoom.getHostUserId()).thenReturn(1L);
    DebateRoom endedRoom = mock(DebateRoom.class);
    when(endedRoom.getId()).thenReturn(2L);
    when(endedRoom.getHostUserId()).thenReturn(1L);
    when(endedRoom.getEndedAt()).thenReturn(LocalDateTime.now());
    DebateRoomSession runningSession =
        DebateRoomSession.builder()
            .debateRoomId(1L)
            .status(DebateRoomSession.STATUS_IN_PROGRESS)
            .members(
                List.of(
                    DebateRoomSession.Member.builder()
                        .userId(2L)
                        .role(DebateRoomSession.ROLE_PARTICIPANT)
                        .build()))
            .build();
    when(groupRepository.existsById(30L)).thenReturn(true);
    when(roomRepository.searchByGroup(eq(30L), any()))
        .thenReturn(new PageImpl<>(List.of(runningRoom, endedRoom), PageRequest.of(0, 10), 2));
    when(sessionRepository.findAllById(List.of(1L, 2L))).thenReturn(List.of(runningSession));

    List<DebateRoomDetailRes> rooms = service.readDebateRoomList(30L, 0).getDebateRooms();

    assertThat(rooms)
        .extracting(DebateRoomDetailRes::getStatus, DebateRoomDetailRes::isInProgress)
        .containsExactly(
            tuple(DebateRoomSession.STATUS_IN_PROGRESS, true),
            tuple(DebateRoomSession.STATUS_FINISHED, false));
    assertThat(rooms.get(0).getParticipantCount()).isEqualTo(1);
  }

  @Test
  void publishesAbortedStateBeforeDeletingAnActiveRoom() {
    User teacher = new User(1L, 1_001L, "teacher@example.com");
    teacher.completeOnboarding("교사", 1, UserRole.ROLE_TEACHER);
    DebateRoom room = mock(DebateRoom.class);
    DebateRoomSession session =
        DebateRoomSession.builder()
            .debateRoomId(77L)
            .status(DebateRoomSession.STATUS_IN_PROGRESS)
            .stateVersion(10L)
            .recorderSessionId("recorder-77")
            .build();

    when(currentUserIdProvider.currentUserId()).thenReturn(1L);
    when(userRepository.findById(1L)).thenReturn(Optional.of(teacher));
    when(roomRepository.findById(77L)).thenReturn(Optional.of(room));
    when(room.getId()).thenReturn(77L);
    when(room.getGroupId()).thenReturn(30L);
    when(groupRepository.existsByGroupIdAndOwnerUserId(30L, 1L)).thenReturn(true);
    when(sessionRepository.findById(77L)).thenReturn(Optional.of(session));

    service.deleteDebateRoom(77L);

    InOrder order = inOrder(
        sessionRepository,
        statePublisher,
        recorderSessionService,
        room,
        stageDeadlineSynchronizer,
        mediaReconcileSynchronizer);
    order.verify(sessionRepository).findById(77L);
    var stateCaptor = org.mockito.ArgumentCaptor.forClass(WaitingRoomStateRes.class);
    order.verify(statePublisher)
        .publish(
            org.mockito.ArgumentMatchers.eq(DebateRoomStateEventType.DEBATE_ABORTED),
            stateCaptor.capture(),
            org.mockito.ArgumentMatchers.eq("토론이 종료되었습니다"));
    order.verify(recorderSessionService).cancel(77L, "recorder-77", "ROOM_DELETED");
    order.verify(room).softDelete();
    order.verify(sessionRepository).deleteById(77L);
    order.verify(stageDeadlineSynchronizer).remove(77L);
    order.verify(mediaReconcileSynchronizer).remove(77L);
    verify(roomLockRegistry)
        .withLock(eq(77L), org.mockito.ArgumentMatchers.<Supplier<DebateRoomCommonRes>>any());

    assertThat(stateCaptor.getValue().getDebateRoomId()).isEqualTo(77L);
    assertThat(stateCaptor.getValue().getStatus()).isEqualTo(DebateRoomSession.STATUS_FINISHED);
    assertThat(stateCaptor.getValue().getStateVersion()).isEqualTo(10L);
  }

  @Test
  void deletesRoomWithoutPublishingWhenRedisSessionIsMissing() {
    User teacher = new User(1L, 1_001L, "teacher@example.com");
    teacher.completeOnboarding("교사", 1, UserRole.ROLE_TEACHER);
    DebateRoom room = mock(DebateRoom.class);

    when(currentUserIdProvider.currentUserId()).thenReturn(1L);
    when(userRepository.findById(1L)).thenReturn(Optional.of(teacher));
    when(roomRepository.findById(77L)).thenReturn(Optional.of(room));
    when(room.getId()).thenReturn(77L);
    when(room.getGroupId()).thenReturn(30L);
    when(groupRepository.existsByGroupIdAndOwnerUserId(30L, 1L)).thenReturn(true);
    when(sessionRepository.findById(77L)).thenReturn(Optional.empty());

    service.deleteDebateRoom(77L);

    verify(statePublisher, never()).publish(any(), any(), any());
    verify(recorderSessionService, never()).cancel(any(), any(), any());
    verify(room).softDelete();
    verify(sessionRepository).deleteById(77L);
  }

  @Test
  void doesNotCancelRecorderForWaitingRoomSession() {
    User teacher = new User(1L, 1_001L, "teacher@example.com");
    teacher.completeOnboarding("교사", 1, UserRole.ROLE_TEACHER);
    DebateRoom room = mock(DebateRoom.class);
    DebateRoomSession session =
        DebateRoomSession.builder()
            .debateRoomId(77L)
            .status(DebateRoomSession.STATUS_WAITING)
            .recorderSessionId("recorder-77")
            .build();

    when(currentUserIdProvider.currentUserId()).thenReturn(1L);
    when(userRepository.findById(1L)).thenReturn(Optional.of(teacher));
    when(roomRepository.findById(77L)).thenReturn(Optional.of(room));
    when(room.getId()).thenReturn(77L);
    when(room.getGroupId()).thenReturn(30L);
    when(groupRepository.existsByGroupIdAndOwnerUserId(30L, 1L)).thenReturn(true);
    when(sessionRepository.findById(77L)).thenReturn(Optional.of(session));

    service.deleteDebateRoom(77L);

    verify(recorderSessionService, never()).cancel(any(), any(), any());
    verify(room).softDelete();
    verify(sessionRepository).deleteById(77L);
  }

  @Test
  void deletesRoomEvenWhenRecorderCancellationFails() {
    User teacher = new User(1L, 1_001L, "teacher@example.com");
    teacher.completeOnboarding("교사", 1, UserRole.ROLE_TEACHER);
    DebateRoom room = mock(DebateRoom.class);
    DebateRoomSession session =
        DebateRoomSession.builder()
            .debateRoomId(77L)
            .status(DebateRoomSession.STATUS_IN_PROGRESS)
            .recorderSessionId("recorder-77")
            .build();

    when(currentUserIdProvider.currentUserId()).thenReturn(1L);
    when(userRepository.findById(1L)).thenReturn(Optional.of(teacher));
    when(roomRepository.findById(77L)).thenReturn(Optional.of(room));
    when(room.getId()).thenReturn(77L);
    when(room.getGroupId()).thenReturn(30L);
    when(groupRepository.existsByGroupIdAndOwnerUserId(30L, 1L)).thenReturn(true);
    when(sessionRepository.findById(77L)).thenReturn(Optional.of(session));
    doThrow(new IllegalStateException("recorder unavailable"))
        .when(recorderSessionService)
        .cancel(77L, "recorder-77", "ROOM_DELETED");

    service.deleteDebateRoom(77L);

    verify(recorderSessionService).cancel(77L, "recorder-77", "ROOM_DELETED");
    verify(room).softDelete();
    verify(sessionRepository).deleteById(77L);
  }
}
