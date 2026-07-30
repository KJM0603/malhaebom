package com.ssafy.MalhaeBom.livekit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.debate.domain.DebateRoom;
import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomSessionRepository;
import com.ssafy.MalhaeBom.group.domain.GroupMemberId;
import com.ssafy.MalhaeBom.group.repository.GroupMemberRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class LiveKitRoomAccessServiceTests {

  @Test
  void derivesParticipantPermissionFromRedisState() {
    CurrentUserIdProvider currentUser = Mockito.mock(CurrentUserIdProvider.class);
    DebateRoomRepository roomRepository = Mockito.mock(DebateRoomRepository.class);
    DebateRoomSessionRepository sessionRepository = Mockito.mock(DebateRoomSessionRepository.class);
    GroupMemberRepository groupMembers = Mockito.mock(GroupMemberRepository.class);
    LiveKitTokenService tokenService = Mockito.mock(LiveKitTokenService.class);
    LiveKitProperties properties = new LiveKitProperties("key", "secret", 3600, "ws://localhost:7880");
    LiveKitRoomAccessService service =
        new LiveKitRoomAccessService(
            currentUser, roomRepository, sessionRepository, groupMembers, tokenService, properties);

    DebateRoom room = DebateRoom.builder().id(10L).groupId(3L).build();
    DebateRoomSession session = DebateRoomSession.builder()
        .debateRoomId(10L)
        .status(DebateRoomSession.STATUS_IN_PROGRESS)
        .currentSpeakerIds(List.of(1L))
        .members(
            List.of(
                DebateRoomSession.Member.builder()
                    .userId(2L)
                    .role(DebateRoomSession.ROLE_PARTICIPANT)
                    .build()))
        .build();
    when(currentUser.currentUserId()).thenReturn(2L);
    when(roomRepository.findById(10L)).thenReturn(Optional.of(room));
    when(sessionRepository.findById(10L)).thenReturn(Optional.of(session));
    when(tokenService.createJoinToken(10L, 2L, ParticipantType.PARTICIPANT, true))
        .thenReturn("participant-token");
    when(tokenService.roomName(10L)).thenReturn("malhaebom-debate-10");
    when(tokenService.identity(2L)).thenReturn("user-2");

    assertThat(service.issueToken(10L).token()).isEqualTo("participant-token");
    verify(tokenService).createJoinToken(10L, 2L, ParticipantType.PARTICIPANT, true);
  }

  @Test
  void derivesSpectatorPermissionFromGroupMembershipWhenNotInSession() {
    CurrentUserIdProvider currentUser = Mockito.mock(CurrentUserIdProvider.class);
    DebateRoomRepository roomRepository = Mockito.mock(DebateRoomRepository.class);
    DebateRoomSessionRepository sessionRepository = Mockito.mock(DebateRoomSessionRepository.class);
    GroupMemberRepository groupMembers = Mockito.mock(GroupMemberRepository.class);
    LiveKitTokenService tokenService = Mockito.mock(LiveKitTokenService.class);
    LiveKitProperties properties = new LiveKitProperties("key", "secret", 3600, "ws://localhost:7880");
    LiveKitRoomAccessService service =
        new LiveKitRoomAccessService(
            currentUser, roomRepository, sessionRepository, groupMembers, tokenService, properties);

    DebateRoom room = DebateRoom.builder().id(10L).groupId(3L).build();
    DebateRoomSession session = DebateRoomSession.builder()
        .debateRoomId(10L)
        .status(DebateRoomSession.STATUS_IN_PROGRESS)
        .members(List.of())
        .build();
    when(currentUser.currentUserId()).thenReturn(7L);
    when(roomRepository.findById(10L)).thenReturn(Optional.of(room));
    when(sessionRepository.findById(10L)).thenReturn(Optional.of(session));
    when(groupMembers.existsById(new GroupMemberId(7L, 3L))).thenReturn(true);
    when(tokenService.createJoinToken(10L, 7L, ParticipantType.SPECTATOR, false))
        .thenReturn("spectator-token");
    when(tokenService.roomName(10L)).thenReturn("malhaebom-debate-10");
    when(tokenService.identity(7L)).thenReturn("user-7");

    assertThat(service.issueToken(10L).token()).isEqualTo("spectator-token");
  }

  @Test
  void keepsParticipantPublishPermissionDuringPreparationBeforeTheirTurn() {
    CurrentUserIdProvider currentUser = Mockito.mock(CurrentUserIdProvider.class);
    DebateRoomRepository roomRepository = Mockito.mock(DebateRoomRepository.class);
    DebateRoomSessionRepository sessionRepository = Mockito.mock(DebateRoomSessionRepository.class);
    GroupMemberRepository groupMembers = Mockito.mock(GroupMemberRepository.class);
    LiveKitTokenService tokenService = Mockito.mock(LiveKitTokenService.class);
    LiveKitRoomAccessService service =
        new LiveKitRoomAccessService(
            currentUser,
            roomRepository,
            sessionRepository,
            groupMembers,
            tokenService,
            new LiveKitProperties("key", "secret", 3600, "ws://localhost:7880"));

    DebateRoom room = DebateRoom.builder().id(10L).groupId(3L).build();
    DebateRoomSession session =
        DebateRoomSession.builder()
            .debateRoomId(10L)
            .status(DebateRoomSession.STATUS_PREPARING)
            .currentSpeakerIds(List.of(1L))
            .members(
                List.of(
                    DebateRoomSession.Member.builder()
                        .userId(2L)
                        .role(DebateRoomSession.ROLE_PARTICIPANT)
                        .build()))
            .build();
    when(currentUser.currentUserId()).thenReturn(2L);
    when(roomRepository.findById(10L)).thenReturn(Optional.of(room));
    when(sessionRepository.findById(10L)).thenReturn(Optional.of(session));
    when(tokenService.createJoinToken(10L, 2L, ParticipantType.PARTICIPANT, true))
        .thenReturn("participant-token");
    when(tokenService.roomName(10L)).thenReturn("malhaebom-debate-10");
    when(tokenService.identity(2L)).thenReturn("user-2");

    assertThat(service.issueToken(10L).token()).isEqualTo("participant-token");
    verify(tokenService).createJoinToken(10L, 2L, ParticipantType.PARTICIPANT, true);
  }

  @Test
  void rejectsUserOutsideTheRoomGroup() {
    CurrentUserIdProvider currentUser = Mockito.mock(CurrentUserIdProvider.class);
    DebateRoomRepository roomRepository = Mockito.mock(DebateRoomRepository.class);
    DebateRoomSessionRepository sessionRepository = Mockito.mock(DebateRoomSessionRepository.class);
    GroupMemberRepository groupMembers = Mockito.mock(GroupMemberRepository.class);
    LiveKitTokenService tokenService = Mockito.mock(LiveKitTokenService.class);
    LiveKitRoomAccessService service =
        new LiveKitRoomAccessService(
            currentUser,
            roomRepository,
            sessionRepository,
            groupMembers,
            tokenService,
            new LiveKitProperties("key", "secret", 3600));

    when(currentUser.currentUserId()).thenReturn(7L);
    when(roomRepository.findById(10L))
        .thenReturn(Optional.of(DebateRoom.builder().id(10L).groupId(3L).build()));
    when(sessionRepository.findById(10L))
        .thenReturn(Optional.of(DebateRoomSession.builder().debateRoomId(10L).build()));
    when(groupMembers.existsById(new GroupMemberId(7L, 3L))).thenReturn(false);

    assertThatThrownBy(() -> service.issueToken(10L))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("대기방에 입장하지 않았습니다");
  }
}
