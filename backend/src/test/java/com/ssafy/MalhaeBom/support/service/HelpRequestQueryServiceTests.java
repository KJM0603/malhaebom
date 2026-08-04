package com.ssafy.MalhaeBom.support.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.debate.domain.DebateRoom;
import com.ssafy.MalhaeBom.group.domain.LearningGroup;
import com.ssafy.MalhaeBom.group.repository.LearningGroupRepository;
import com.ssafy.MalhaeBom.support.domain.HelpRequestLog;
import com.ssafy.MalhaeBom.support.repository.HelpRequestLogRepository;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.domain.UserRole;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

@ExtendWith(MockitoExtension.class)
class HelpRequestQueryServiceTests {

  @Mock private CurrentUserIdProvider currentUserIdProvider;
  @Mock private UserRepository userRepository;
  @Mock private LearningGroupRepository learningGroupRepository;
  @Mock private HelpRequestLogRepository helpRequestLogRepository;

  private HelpRequestQueryService service;

  @BeforeEach
  void setUp() {
    service =
        new HelpRequestQueryService(
            currentUserIdProvider,
            userRepository,
            learningGroupRepository,
            helpRequestLogRepository);
  }

  @Test
  void managedGroupHelpRequestsAreRequestedNewestFirst() {
    User teacher = user(10L, UserRole.ROLE_TEACHER);
    LearningGroup group = mock(LearningGroup.class);
    PageRequest pageable =
        PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "createdAt"));
    when(currentUserIdProvider.currentUserId()).thenReturn(10L);
    when(userRepository.findById(10L)).thenReturn(Optional.of(teacher));
    when(learningGroupRepository.findById(1L)).thenReturn(Optional.of(group));
    when(group.getOwnerUserId()).thenReturn(10L);
    when(helpRequestLogRepository.findAllByDebateRoomGroupId(1L, pageable))
        .thenReturn(new PageImpl<HelpRequestLog>(List.of(), pageable, 0));

    assertThat(service.getGroupHelpRequests(1L, 0, 10).content()).isEmpty();

    verify(helpRequestLogRepository).findAllByDebateRoomGroupId(1L, pageable);
  }

  /** 교사 대시보드 호출 기록은 학생 아바타를 함께 보여주므로 요청자의 profileImageId 가 필요하다. */
  @Test
  void helpRequestLogCarriesRequesterProfileImageId() {
    User teacher = user(10L, UserRole.ROLE_TEACHER);
    User requester = user(20L, UserRole.ROLE_STUDENT);
    requester.updateProfileImage(5);
    LearningGroup group = mock(LearningGroup.class);
    HelpRequestLog log = mock(HelpRequestLog.class);
    DebateRoom room = mock(DebateRoom.class);
    PageRequest pageable = PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "createdAt"));
    when(currentUserIdProvider.currentUserId()).thenReturn(10L);
    when(userRepository.findById(10L)).thenReturn(Optional.of(teacher));
    when(learningGroupRepository.findById(1L)).thenReturn(Optional.of(group));
    when(group.getOwnerUserId()).thenReturn(10L);
    when(log.getDebateRoom()).thenReturn(room);
    when(log.getRequesterUserId()).thenReturn(20L);
    when(log.getRequester()).thenReturn(requester);
    when(helpRequestLogRepository.findAllByDebateRoomGroupId(1L, pageable))
        .thenReturn(new PageImpl<>(List.of(log), pageable, 1));

    assertThat(service.getGroupHelpRequests(1L, 0, 10).content())
        .singleElement()
        .satisfies(
            response -> {
              assertThat(response.requesterUserId()).isEqualTo(20L);
              assertThat(response.requesterName()).isEqualTo("테스트 사용자");
              assertThat(response.requesterProfileImageId()).isEqualTo(5);
            });
  }

  @Test
  void studentCannotReadHelpRequestLogs() {
    User student = user(20L, UserRole.ROLE_STUDENT);
    when(currentUserIdProvider.currentUserId()).thenReturn(20L);
    when(userRepository.findById(20L)).thenReturn(Optional.of(student));

    assertThatThrownBy(() -> service.getGroupHelpRequests(1L, 0, 10))
        .isInstanceOfSatisfying(
            BusinessException.class,
            exception -> assertThat(exception.errorCode()).isEqualTo(ErrorCode.FORBIDDEN));
  }

  private User user(Long id, UserRole role) {
    User user = new User(id, id + 1_000L, "user-" + id + "@example.com");
    user.completeOnboarding("테스트 사용자", 1, role);
    return user;
  }
}
