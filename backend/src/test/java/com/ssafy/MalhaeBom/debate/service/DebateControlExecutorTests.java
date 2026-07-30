package com.ssafy.MalhaeBom.debate.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.dto.response.DebateRoomStateEventType;
import com.ssafy.MalhaeBom.livekit.LiveKitControlPort;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

class DebateControlExecutorTests {

  @Test
  void retriesOnlyFailedParticipantsAndSucceedsOnSecondAttempt() {
    LiveKitControlPort controlPort = Mockito.mock(LiveKitControlPort.class);
    DebateRoomStatePublisher statePublisher = Mockito.mock(DebateRoomStatePublisher.class);
    DebateControlExecutor executor = new DebateControlExecutor(controlPort, statePublisher);
    DebateRoomSession target = session(DebateRoomSession.STATUS_IN_PROGRESS);
    DebateRoomSession previous = session(DebateRoomSession.STATUS_PREPARING);

    when(controlPort.apply(any(), anySet()))
        .thenReturn(Set.of(2L))
        .thenReturn(Set.of());

    assertThat(executor.apply(target, previous)).isTrue();

    ArgumentCaptor<Set<Long>> userIds = ArgumentCaptor.forClass(Set.class);
    verify(controlPort, times(2)).apply(any(), userIds.capture());
    assertThat(userIds.getAllValues()).containsExactly(Set.of(1L, 2L), Set.of(2L));
    verify(statePublisher)
        .publish(
            eq(DebateRoomStateEventType.CONTROL_RETRYING),
            any(com.ssafy.MalhaeBom.debate.dto.response.WaitingRoomStateRes.class));
  }

  @Test
  void stopsAfterThreeAttemptsAndPublishesFailure() {
    LiveKitControlPort controlPort = Mockito.mock(LiveKitControlPort.class);
    DebateRoomStatePublisher statePublisher = Mockito.mock(DebateRoomStatePublisher.class);
    DebateControlExecutor executor = new DebateControlExecutor(controlPort, statePublisher);
    DebateRoomSession target = session(DebateRoomSession.STATUS_IN_PROGRESS);
    DebateRoomSession previous = session(DebateRoomSession.STATUS_PREPARING);

    when(controlPort.apply(any(), anySet())).thenReturn(Set.of(2L));

    assertThat(executor.apply(target, previous)).isFalse();

    verify(controlPort, times(3)).apply(any(), anySet());
    verify(statePublisher)
        .publish(
            eq(DebateRoomStateEventType.CONTROL_FAILED),
            any(com.ssafy.MalhaeBom.debate.dto.response.WaitingRoomStateRes.class));
  }

  @Test
  void excludesSpectatorsFromLiveKitControlTargets() {
    LiveKitControlPort controlPort = Mockito.mock(LiveKitControlPort.class);
    DebateRoomStatePublisher statePublisher = Mockito.mock(DebateRoomStatePublisher.class);
    DebateControlExecutor executor = new DebateControlExecutor(controlPort, statePublisher);
    DebateRoomSession target =
        DebateRoomSession.builder()
            .debateRoomId(1L)
            .status(DebateRoomSession.STATUS_PREPARING)
            .members(
                List.of(
                    DebateRoomSession.Member.builder()
                        .userId(1L)
                        .role(DebateRoomSession.ROLE_PARTICIPANT)
                        .build(),
                    DebateRoomSession.Member.builder()
                        .userId(99L)
                        .role(DebateRoomSession.ROLE_SPECTATOR)
                        .build()))
            .build();

    when(controlPort.apply(any(), anySet())).thenReturn(Set.of());

    assertThat(executor.apply(target, target)).isTrue();

    verify(controlPort).apply(any(), eq(Set.of(1L)));
  }

  private DebateRoomSession session(String status) {
    return DebateRoomSession.builder()
        .debateRoomId(1L)
        .status(status)
        .currentSpeakerIds(List.of(1L))
        .members(
            List.of(
                DebateRoomSession.Member.builder()
                    .userId(1L)
                    .userName("user-1")
                    .role(DebateRoomSession.ROLE_PARTICIPANT)
                    .build(),
                DebateRoomSession.Member.builder()
                    .userId(2L)
                    .userName("user-2")
                    .role(DebateRoomSession.ROLE_PARTICIPANT)
                    .build()))
        .build();
  }
}
