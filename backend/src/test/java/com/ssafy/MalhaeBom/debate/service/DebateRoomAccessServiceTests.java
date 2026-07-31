package com.ssafy.MalhaeBom.debate.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.debate.domain.DebateRoom;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRepository;
import com.ssafy.MalhaeBom.group.domain.GroupMemberId;
import com.ssafy.MalhaeBom.group.repository.GroupMemberRepository;
import com.ssafy.MalhaeBom.group.repository.LearningGroupRepository;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DebateRoomAccessServiceTests {

  private final DebateRoomRepository roomRepository = mock(DebateRoomRepository.class);
  private final GroupMemberRepository groupMemberRepository = mock(GroupMemberRepository.class);
  private final LearningGroupRepository learningGroupRepository =
      mock(LearningGroupRepository.class);
  private final UserRepository userRepository = mock(UserRepository.class);
  private final DebateRoomAccessService service =
      new DebateRoomAccessService(
          roomRepository, groupMemberRepository, learningGroupRepository, userRepository);

  @BeforeEach
  void setUp() {
    DebateRoom room = DebateRoom.builder().id(10L).groupId(30L).build();
    when(roomRepository.findById(10L)).thenReturn(Optional.of(room));
    for (long userId : new long[] {20L, 40L, 50L, 99L}) {
      when(userRepository.findById(userId))
          .thenReturn(Optional.of(new User(userId, 1_000L + userId, userId + "@example.com")));
    }
  }

  @Test
  void doesNotTrustSessionMembershipWithoutGroupMembership() {
    assertThat(service.canAccess(10L, 20L)).isFalse();
  }

  @Test
  void allowsGroupOwnerAndMemberToSpectate() {
    when(learningGroupRepository.existsByGroupIdAndOwnerUserId(30L, 40L)).thenReturn(true);
    when(groupMemberRepository.existsById(new GroupMemberId(50L, 30L))).thenReturn(true);

    assertThat(service.canAccess(10L, 40L)).isTrue();
    assertThat(service.canAccess(10L, 50L)).isTrue();
  }

  @Test
  void rejectsOutsiderAndMissingRoomSession() {
    assertThat(service.canAccess(10L, 99L)).isFalse();
    assertThat(service.canAccess(999L, 99L)).isFalse();
  }

  @Test
  void rejectsWithdrawnGroupMember() {
    User withdrawn = new User(60L, 1_060L, "60@example.com");
    withdrawn.withdraw(LocalDateTime.now());
    when(userRepository.findById(60L)).thenReturn(Optional.of(withdrawn));
    when(groupMemberRepository.existsById(new GroupMemberId(60L, 30L))).thenReturn(true);

    assertThat(service.canAccess(10L, 60L)).isFalse();
  }
}
