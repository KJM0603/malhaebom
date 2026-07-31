package com.ssafy.MalhaeBom.debate.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.debate.dto.request.DebateRoomCreateReq;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomSessionRepository;
import com.ssafy.MalhaeBom.group.repository.LearningGroupRepository;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.domain.UserRole;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class DebateRoomServiceTests {

  @Test
  void rejectsRoomCreationInAnotherTeachersGroup() {
    CurrentUserIdProvider currentUserIdProvider = mock(CurrentUserIdProvider.class);
    UserRepository userRepository = mock(UserRepository.class);
    LearningGroupRepository groupRepository = mock(LearningGroupRepository.class);
    DebateRoomRepository roomRepository = mock(DebateRoomRepository.class);
    DebateRoomSessionRepository sessionRepository = mock(DebateRoomSessionRepository.class);
    DebateRoomService service =
        new DebateRoomService(
            currentUserIdProvider,
            userRepository,
            groupRepository,
            roomRepository,
            sessionRepository);
    User teacher = new User(1L, 1_001L, "teacher@example.com");
    teacher.completeOnboarding("교사", 1, UserRole.ROLE_TEACHER);
    DebateRoomCreateReq request = mock(DebateRoomCreateReq.class);
    when(request.getGroupId()).thenReturn(30L);
    when(currentUserIdProvider.currentUserId()).thenReturn(1L);
    when(userRepository.findById(1L)).thenReturn(Optional.of(teacher));
    when(groupRepository.existsById(30L)).thenReturn(true);

    assertThatThrownBy(() -> service.createDebateRoom(request))
        .isInstanceOfSatisfying(
            BusinessException.class,
            exception -> assertThat(exception.errorCode()).isEqualTo(ErrorCode.FORBIDDEN));

    verify(roomRepository, never()).save(org.mockito.ArgumentMatchers.any());
    verify(sessionRepository, never()).save(org.mockito.ArgumentMatchers.any());
  }
}
