package com.ssafy.MalhaeBom.debate.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.repository.DebateScheduleIndex;
import org.junit.jupiter.api.Test;

class DebateStageDeadlineSynchronizerTests {

  private final DebateScheduleIndex scheduleIndex = mock(DebateScheduleIndex.class);
  private final DebateStageDeadlineSynchronizer synchronizer =
      new DebateStageDeadlineSynchronizer(scheduleIndex);

  @Test
  void schedulesPreparingAndInProgressSessionsWithADeadline() {
    DebateRoomSession preparing = session(10L, DebateRoomSession.STATUS_PREPARING, false, 1_000L);
    DebateRoomSession inProgress =
        session(20L, DebateRoomSession.STATUS_IN_PROGRESS, false, 2_000L);

    synchronizer.synchronize(preparing);
    synchronizer.synchronize(inProgress);

    verify(scheduleIndex).scheduleStage(10L, 1_000L);
    verify(scheduleIndex).scheduleStage(20L, 2_000L);
  }

  @Test
  void removesWaitingPausedFinishedAndMissingDeadlineSessions() {
    synchronizer.synchronize(session(10L, DebateRoomSession.STATUS_WAITING, false, null));
    synchronizer.synchronize(session(20L, DebateRoomSession.STATUS_IN_PROGRESS, true, null));
    synchronizer.synchronize(session(30L, DebateRoomSession.STATUS_FINISHED, false, null));
    synchronizer.synchronize(session(40L, DebateRoomSession.STATUS_PREPARING, false, null));

    verify(scheduleIndex).removeStage(10L);
    verify(scheduleIndex).removeStage(20L);
    verify(scheduleIndex).removeStage(30L);
    verify(scheduleIndex).removeStage(40L);
  }

  @Test
  void doesNotPropagateIndexFailuresAfterTheSessionWasSaved() {
    DebateRoomSession session =
        session(10L, DebateRoomSession.STATUS_IN_PROGRESS, false, 1_000L);
    doThrow(new IllegalStateException("redis unavailable"))
        .when(scheduleIndex)
        .scheduleStage(10L, 1_000L);

    assertThatCode(() -> synchronizer.synchronize(session)).doesNotThrowAnyException();
  }

  @Test
  void removesADeletedRoomWithoutLoadingItsSession() {
    synchronizer.remove(10L);
    synchronizer.remove(10L);

    verify(scheduleIndex, times(2)).removeStage(10L);
  }

  @Test
  void schedulesAnExplicitRetryScoreWithoutPropagatingIndexFailures() {
    doThrow(new IllegalStateException("redis unavailable"))
        .when(scheduleIndex)
        .scheduleStage(20L, 2_000L);

    assertThatCode(() -> synchronizer.scheduleAt(10L, 1_000L)).doesNotThrowAnyException();
    assertThatCode(() -> synchronizer.scheduleAt(20L, 2_000L)).doesNotThrowAnyException();

    verify(scheduleIndex).scheduleStage(10L, 1_000L);
    verify(scheduleIndex).scheduleStage(20L, 2_000L);
  }

  private static DebateRoomSession session(
      long roomId, String status, boolean paused, Long stageEndsAtEpochMillis) {
    return DebateRoomSession.builder()
        .debateRoomId(roomId)
        .status(status)
        .paused(paused)
        .stageEndsAtEpochMillis(stageEndsAtEpochMillis)
        .build();
  }
}
