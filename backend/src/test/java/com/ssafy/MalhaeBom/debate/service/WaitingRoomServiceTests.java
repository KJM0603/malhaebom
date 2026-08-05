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
import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.dto.response.WaitingRoomStateRes;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomSessionRepository;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.domain.UserRole;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import com.ssafy.MalhaeBom.livekit.LiveKitParticipantRoleService;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class WaitingRoomServiceTests {

  private final CurrentUserIdProvider currentUserIdProvider = mock(CurrentUserIdProvider.class);
  private final UserRepository userRepository = mock(UserRepository.class);
  private final DebateRoomSessionRepository sessionRepository =
      mock(DebateRoomSessionRepository.class);
  private final DebateRoomAccessService accessService = mock(DebateRoomAccessService.class);
  private final LiveKitParticipantRoleService participantRoleService =
      mock(LiveKitParticipantRoleService.class);
  private final WaitingRoomService service =
      new WaitingRoomService(
          currentUserIdProvider,
          userRepository,
          sessionRepository,
          accessService,
          new DebateRoomLockRegistry(),
          participantRoleService);

  @Test
  void rejectsOutsiderBeforeMutatingRedisSession() {
    User user = new User(20L, 1_020L, "20@example.com");
    user.completeOnboarding("테스트 사용자", 1, UserRole.ROLE_STUDENT);
    when(currentUserIdProvider.currentUserId()).thenReturn(20L);
    when(userRepository.findById(20L)).thenReturn(Optional.of(user));
    when(accessService.canAccess(10L, 20L)).thenReturn(false);

    assertThatThrownBy(() -> service.enter(10L))
        .isInstanceOfSatisfying(
            BusinessException.class,
            exception -> assertThat(exception.errorCode()).isEqualTo(ErrorCode.FORBIDDEN));

    verify(sessionRepository, never()).findById(10L);
  }

  @Test
  void persistsAnAuthorizedWaitingRoomMutationWithANewStateVersion() {
    User user = new User(20L, 1_020L, "20@example.com");
    user.completeOnboarding("테스트 사용자", 1, UserRole.ROLE_STUDENT);
    DebateRoomSession session =
        DebateRoomSession.builder()
            .debateRoomId(10L)
            .participantCount(2)
            .status(DebateRoomSession.STATUS_WAITING)
            .build();
    when(currentUserIdProvider.currentUserId()).thenReturn(20L);
    when(userRepository.findById(20L)).thenReturn(Optional.of(user));
    when(accessService.canAccess(10L, 20L)).thenReturn(true);
    when(sessionRepository.findById(10L)).thenReturn(Optional.of(session));

    assertThat(service.enter(10L).getStateVersion()).isEqualTo(1L);

    verify(sessionRepository).save(session);
  }

  @Test
  void removesWaitingParticipantAndRevokesItsLiveKitPermission() {
    User user = new User(20L, 1_020L, "20@example.com");
    user.completeOnboarding("test user", 1, UserRole.ROLE_STUDENT);
    DebateRoomSession session =
        DebateRoomSession.builder()
            .debateRoomId(10L)
            .participantCount(2)
            .status(DebateRoomSession.STATUS_WAITING)
            .members(
                new java.util.ArrayList<>(
                    java.util.List.of(
                        DebateRoomSession.Member.builder()
                            .userId(20L)
                            .role(DebateRoomSession.ROLE_PARTICIPANT)
                            .build())))
            .build();
    when(currentUserIdProvider.currentUserId()).thenReturn(20L);
    when(userRepository.findById(20L)).thenReturn(Optional.of(user));
    when(accessService.canAccess(10L, 20L)).thenReturn(true);
    when(sessionRepository.findById(10L)).thenReturn(Optional.of(session));

    assertThat(service.leave(10L).getParticipants()).isEmpty();

    verify(participantRoleService).revokeParticipantConnection(10L, 20L);
    verify(sessionRepository).save(session);
  }

  @Test
  void validatesActiveParticipantDowngradeBeforeRevokingLiveKitPermission() {
    User user = new User(20L, 1_020L, "20@example.com");
    user.completeOnboarding("테스트 사용자", 1, UserRole.ROLE_STUDENT);
    DebateRoomSession session =
        DebateRoomSession.builder()
            .debateRoomId(10L)
            .status(DebateRoomSession.STATUS_IN_PROGRESS)
            .members(
                java.util.List.of(
                    DebateRoomSession.Member.builder()
                        .userId(20L)
                        .role(DebateRoomSession.ROLE_PARTICIPANT)
                        .build()))
            .build();
    when(currentUserIdProvider.currentUserId()).thenReturn(20L);
    when(userRepository.findById(20L)).thenReturn(Optional.of(user));
    when(accessService.canAccess(10L, 20L)).thenReturn(true);
    when(sessionRepository.findById(10L)).thenReturn(Optional.of(session));

    assertThatThrownBy(() -> service.becomeSpectator(10L))
        .isInstanceOfSatisfying(
            BusinessException.class,
            exception ->
                assertThat(exception.errorCode()).isEqualTo(ErrorCode.DEBATE_ALREADY_STARTED));

    verify(participantRoleService, never()).revokeParticipantConnection(10L, 20L);
    verify(sessionRepository, never()).save(session);
  }

  @Test
  void releasesASingleSelectedSlotAndBroadcastsTheUpdatedState() {
    User user = new User(20L, 1_020L, "20@example.com");
    user.completeOnboarding("테스트 사용자", 1, UserRole.ROLE_STUDENT);
    DebateRoomSession session =
        DebateRoomSession.builder()
            .debateRoomId(10L)
            .participantCount(1)
            .status(DebateRoomSession.STATUS_WAITING)
            .steps(
                java.util.List.of(
                    DebateRoomSession.Step.builder()
                        .order(1)
                        .side(DebateRoomSession.SIDE_PRO)
                        .label("찬성 입론")
                        .seconds(120L)
                        .build()))
            .roleAssignments(
                java.util.List.of(
                    DebateRoomSession.RoleAssignment.builder()
                        .stepOrder(1)
                        .side(DebateRoomSession.SIDE_PRO)
                        .roleLabel("찬성 입론")
                        .userId(20L)
                        .build()))
            .members(
                new java.util.ArrayList<>(
                    java.util.List.of(
                        DebateRoomSession.Member.builder()
                            .userId(20L)
                            .userName("테스트 사용자")
                            .role(DebateRoomSession.ROLE_PARTICIPANT)
                            .team(DebateRoomSession.SIDE_PRO)
                            .ready(true)
                            .build())))
            .build();
    when(currentUserIdProvider.currentUserId()).thenReturn(20L);
    when(userRepository.findById(20L)).thenReturn(Optional.of(user));
    when(accessService.canAccess(10L, 20L)).thenReturn(true);
    when(sessionRepository.findById(10L)).thenReturn(Optional.of(session));

    WaitingRoomStateRes state = service.releaseRole(10L, 1, DebateRoomSession.SIDE_PRO);

    assertThat(state.getSlots().get(0).getOccupantUserId()).isNull();
    assertThat(state.getParticipants().get(0).getTeam()).isNull();
    assertThat(state.getParticipants().get(0).isReady()).isFalse();
    verify(sessionRepository).save(session);
  }

  @Test
  void restoresLiveKitPermissionWhenSpectatorRoleCannotBeSaved() {
    User user = new User(20L, 1_020L, "20@example.com");
    user.completeOnboarding("테스트 사용자", 1, UserRole.ROLE_STUDENT);
    DebateRoomSession session =
        DebateRoomSession.builder()
            .debateRoomId(10L)
            .participantCount(2)
            .status(DebateRoomSession.STATUS_WAITING)
            .members(
                java.util.List.of(
                    DebateRoomSession.Member.builder()
                        .userId(20L)
                        .role(DebateRoomSession.ROLE_PARTICIPANT)
                        .build()))
            .build();
    when(currentUserIdProvider.currentUserId()).thenReturn(20L);
    when(userRepository.findById(20L)).thenReturn(Optional.of(user));
    when(accessService.canAccess(10L, 20L)).thenReturn(true);
    when(sessionRepository.findById(10L)).thenReturn(Optional.of(session));
    when(sessionRepository.save(session)).thenThrow(new IllegalStateException("redis failed"));

    assertThatThrownBy(() -> service.becomeSpectator(10L))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("redis failed");

    verify(participantRoleService).revokeParticipantConnection(10L, 20L);
    verify(participantRoleService).restoreParticipantConnection(10L, 20L);
  }
}
