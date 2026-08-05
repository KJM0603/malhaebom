package com.ssafy.MalhaeBom.debate.service;

import com.ssafy.MalhaeBom.debate.repository.DebateScheduleIndex;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/** LiveKit activate 이후 media reconcile 파생 인덱스를 best-effort로 관리한다. */
@Service
@RequiredArgsConstructor
@Slf4j
public class DebateMediaReconcileSynchronizer {

  private static final long STAGGER_MULTIPLIER = 2_654_435_761L;

  private final DebateScheduleIndex scheduleIndex;
  private final DebateMediaReconcileProperties properties;
  private final Clock clock;

  public void register(long debateRoomId) {
    scheduleAt(
        debateRoomId,
        clock.millis() + staggerDelayMillis(debateRoomId));
  }

  public void scheduleNext(long debateRoomId, Instant completedAt) {
    scheduleAt(debateRoomId, completedAt.plusMillis(properties.intervalMillis()).toEpochMilli());
  }

  public void scheduleAt(long debateRoomId, long dueAtEpochMillis) {
    try {
      scheduleIndex.scheduleMediaReconcile(debateRoomId, dueAtEpochMillis);
    } catch (RuntimeException exception) {
      log.error(
          "토론 미디어 reconcile 인덱스 예약에 실패했습니다. roomId={}, dueAt={}",
          debateRoomId,
          dueAtEpochMillis,
          exception);
    }
  }

  public void remove(long debateRoomId) {
    try {
      scheduleIndex.removeMediaReconcile(debateRoomId);
    } catch (RuntimeException exception) {
      log.error("토론 미디어 reconcile 인덱스 제거에 실패했습니다. roomId={}", debateRoomId, exception);
    }
  }

  long staggerDelayMillis(long debateRoomId) {
    return Math.floorMod(debateRoomId * STAGGER_MULTIPLIER, properties.intervalMillis());
  }
}
