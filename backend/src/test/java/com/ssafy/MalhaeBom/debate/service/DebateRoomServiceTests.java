package com.ssafy.MalhaeBom.debate.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.debate.domain.DebateRoom;
import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.dto.request.DebateRoomCreateReq;
import com.ssafy.MalhaeBom.debate.dto.request.DebateStepReq;
import com.ssafy.MalhaeBom.debate.dto.response.DebateRoomDetailRes;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomSessionRepository;
import com.ssafy.MalhaeBom.group.domain.GroupMemberId;
import com.ssafy.MalhaeBom.group.domain.LearningGroup;
import com.ssafy.MalhaeBom.group.repository.GroupMemberRepository;
import com.ssafy.MalhaeBom.group.repository.LearningGroupRepository;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.domain.UserRole;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

class DebateRoomServiceTests {

  private final CurrentUserIdProvider currentUserIdProvider = mock(CurrentUserIdProvider.class);
  private final UserRepository userRepository = mock(UserRepository.class);
  private final LearningGroupRepository groupRepository = mock(LearningGroupRepository.class);
  private final GroupMemberRepository groupMemberRepository = mock(GroupMemberRepository.class);
  private final DebateRoomRepository roomRepository = mock(DebateRoomRepository.class);
  private final DebateRoomSessionRepository sessionRepository =
      mock(DebateRoomSessionRepository.class);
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
            sessionRepository);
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
}
