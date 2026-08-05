package com.ssafy.MalhaeBom.debate.service;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomSessionRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateScheduleIndex;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DebateMediaReconcileSchedulerTests {

  private static final Instant NOW = Instant.parse("2026-08-04T00:00:00Z");

  private final DebateRoomSessionRepository sessionRepository =
      mock(DebateRoomSessionRepository.class);
  private final DebateScheduleIndex scheduleIndex = mock(DebateScheduleIndex.class);
  private final DebateMediaReconcileSynchronizer synchronizer =
      mock(DebateMediaReconcileSynchronizer.class);
  private final DebateControlExecutor controlExecutor = mock(DebateControlExecutor.class);
  private final DebateMediaReconcileScheduler scheduler =
      new DebateMediaReconcileScheduler(
          sessionRepository,
          scheduleIndex,
          synchronizer,
          controlExecutor,
          new DebateRoomLockRegistry(),
          new DebateMediaReconcileProperties(5_000L, 100),
          Clock.fixed(NOW, ZoneOffset.UTC));

  @BeforeEach
  void setUp() {
    when(scheduleIndex.findDueMediaReconciles(anyLong(), eq(100))).thenReturn(List.of());
  }

  @Test
  void reconcilesOnlyDueRoomsAndSchedulesTheNextLowFrequencyCheck() {
    DebateRoomSession session = activeSession(10L);
    when(scheduleIndex.findDueMediaReconciles(NOW.toEpochMilli(), 100))
        .thenReturn(List.of(10L));
    when(sessionRepository.findById(10L)).thenReturn(Optional.of(session));
    when(controlExecutor.enforceCurrentPolicy(session)).thenReturn(true);

    scheduler.reconcileDueRooms(NOW);

    verify(sessionRepository).findById(10L);
    verify(controlExecutor).enforceCurrentPolicy(session);
    verify(synchronizer).scheduleNext(10L, NOW);
    verify(sessionRepository, never()).findAll();
    verify(sessionRepository, never()).save(org.mockito.ArgumentMatchers.any());
  }

  @Test
  void removesMissingAndFinishedRoomsWithoutCallingLiveKit() {
    DebateRoomSession finished =
        DebateRoomSession.builder()
            .debateRoomId(20L)
            .status(DebateRoomSession.STATUS_FINISHED)
            .build();
    when(scheduleIndex.findDueMediaReconciles(NOW.toEpochMilli(), 100))
        .thenReturn(List.of(10L, 20L));
    when(sessionRepository.findById(10L)).thenReturn(Optional.empty());
    when(sessionRepository.findById(20L)).thenReturn(Optional.of(finished));

    scheduler.reconcileDueRooms(NOW);

    verify(synchronizer).remove(10L);
    verify(synchronizer).remove(20L);
    verify(controlExecutor, never()).enforceCurrentPolicy(org.mockito.ArgumentMatchers.any());
  }

  @Test
  void backsOffFailedMediaControlAndDoesNotRetryBeforeTheDueTime() {
    DebateRoomSession session = activeSession(10L);
    when(scheduleIndex.findDueMediaReconciles(anyLong(), eq(100))).thenReturn(List.of(10L));
    when(sessionRepository.findById(10L)).thenReturn(Optional.of(session));
    when(controlExecutor.enforceCurrentPolicy(session)).thenReturn(false);

    scheduler.reconcileDueRooms(NOW);
    scheduler.reconcileDueRooms(NOW.plusMillis(100L));
    scheduler.reconcileDueRooms(NOW.plusMillis(500L));

    verify(controlExecutor, times(2)).enforceCurrentPolicy(session);
    verify(synchronizer, times(2))
        .scheduleAt(10L, NOW.plusMillis(500L).toEpochMilli());
    verify(synchronizer)
        .scheduleAt(10L, NOW.plusMillis(1_500L).toEpochMilli());
  }

  @Test
  void continuesWithTheNextRoomWhenOneSessionReadFails() {
    DebateRoomSession nextSession = activeSession(20L);
    when(scheduleIndex.findDueMediaReconciles(NOW.toEpochMilli(), 100))
        .thenReturn(List.of(10L, 20L));
    when(sessionRepository.findById(10L))
        .thenThrow(new IllegalStateException("redis read failed"));
    when(sessionRepository.findById(20L)).thenReturn(Optional.of(nextSession));
    when(controlExecutor.enforceCurrentPolicy(nextSession)).thenReturn(true);

    scheduler.reconcileDueRooms(NOW);

    verify(synchronizer).scheduleAt(10L, NOW.plusMillis(500L).toEpochMilli());
    verify(controlExecutor).enforceCurrentPolicy(nextSession);
    verify(synchronizer).scheduleNext(20L, NOW);
  }

  @Test
  void stopsTheTickWhenTheDueIndexCannotBeRead() {
    when(scheduleIndex.findDueMediaReconciles(NOW.toEpochMilli(), 100))
        .thenThrow(new IllegalStateException("redis unavailable"));

    scheduler.reconcileDueRooms(NOW);

    verify(sessionRepository, never()).findById(anyLong());
    verify(controlExecutor, never()).enforceCurrentPolicy(org.mockito.ArgumentMatchers.any());
  }

  private DebateRoomSession activeSession(long debateRoomId) {
    return DebateRoomSession.builder()
        .debateRoomId(debateRoomId)
        .status(DebateRoomSession.STATUS_IN_PROGRESS)
        .build();
  }
}
