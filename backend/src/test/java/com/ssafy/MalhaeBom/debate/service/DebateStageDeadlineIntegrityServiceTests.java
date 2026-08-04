package com.ssafy.MalhaeBom.debate.service;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomSessionRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateScheduleIndex;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class DebateStageDeadlineIntegrityServiceTests {

  private final DebateRoomSessionRepository sessionRepository =
      mock(DebateRoomSessionRepository.class);
  private final DebateScheduleIndex scheduleIndex = mock(DebateScheduleIndex.class);
  private final DebateStageDeadlineSynchronizer synchronizer =
      mock(DebateStageDeadlineSynchronizer.class);
  private final DebateStageDeadlineIntegrityService service =
      new DebateStageDeadlineIntegrityService(
          sessionRepository, scheduleIndex, synchronizer, new DebateRoomLockRegistry());

  @Test
  void repairsMissingAndStaleEntriesFromFreshSessionsWithoutCallingLiveKit() {
    DebateRoomSession active = activeSession(10L, 10_000L);
    DebateRoomSession indexedAfterSnapshot = activeSession(30L, 30_000L);
    when(sessionRepository.findAll()).thenReturn(Arrays.asList(null, active));
    when(scheduleIndex.findAllStageIds()).thenReturn(List.of(10L, 20L, 30L));
    when(sessionRepository.findById(10L)).thenReturn(Optional.of(active));
    when(sessionRepository.findById(20L)).thenReturn(Optional.empty());
    when(sessionRepository.findById(30L)).thenReturn(Optional.of(indexedAfterSnapshot));

    service.synchronizeAll();

    verify(synchronizer).synchronize(active);
    verify(synchronizer).remove(20L);
    verify(synchronizer).synchronize(indexedAfterSnapshot);
  }

  private static DebateRoomSession activeSession(long roomId, long deadline) {
    return DebateRoomSession.builder()
        .debateRoomId(roomId)
        .status(DebateRoomSession.STATUS_IN_PROGRESS)
        .stageEndsAtEpochMillis(deadline)
        .build();
  }
}
