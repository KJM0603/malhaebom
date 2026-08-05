package com.ssafy.MalhaeBom.debate.service;

import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomSessionRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateScheduleIndex;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/** 활성 LiveKit 방의 미디어 정책 drift를 저빈도 batch로 복구한다. */
@Service
@RequiredArgsConstructor
@Slf4j
public class DebateMediaReconcileScheduler {

  private final DebateRoomSessionRepository sessionRepository;
  private final DebateScheduleIndex scheduleIndex;
  private final DebateMediaReconcileSynchronizer synchronizer;
  private final DebateControlExecutor controlExecutor;
  private final DebateRoomLockRegistry roomLockRegistry;
  private final DebateMediaReconcileProperties properties;
  private final Clock clock;
  private final ConcurrentMap<Long, RetryBackoff> retryBackoffs = new ConcurrentHashMap<>();

  @Scheduled(fixedDelayString = "${debate.media-reconcile.scheduler-delay-ms:1000}")
  public void reconcileDueRooms() {
    reconcileDueRooms(clock.instant());
  }

  void reconcileDueRooms(Instant now) {
    List<Long> dueRoomIds;
    try {
      dueRoomIds =
          scheduleIndex.findDueMediaReconciles(now.toEpochMilli(), properties.batchSize());
    } catch (RuntimeException exception) {
      log.error("토론 미디어 reconcile 대상 조회에 실패했습니다.", exception);
      return;
    }

    for (Long debateRoomId : dueRoomIds) {
      if (debateRoomId != null) {
        processDueRoom(debateRoomId, now);
      }
    }
  }

  private void processDueRoom(Long debateRoomId, Instant now) {
    roomLockRegistry.withLock(
        debateRoomId,
        () -> {
          try {
            RetryBackoff retryBackoff = retryBackoffs.get(debateRoomId);
            if (retryBackoff != null && now.isBefore(retryBackoff.retryAt())) {
              synchronizer.scheduleAt(debateRoomId, retryBackoff.retryAt().toEpochMilli());
              return;
            }

            DebateRoomSession session = sessionRepository.findById(debateRoomId).orElse(null);
            if (session == null || !isActive(session)) {
              retryBackoffs.remove(debateRoomId);
              synchronizer.remove(debateRoomId);
              return;
            }

            if (controlExecutor.enforceCurrentPolicy(session)) {
              retryBackoffs.remove(debateRoomId);
              synchronizer.scheduleNext(debateRoomId, now);
              return;
            }
            scheduleRetry(debateRoomId, now);
          } catch (RuntimeException exception) {
            scheduleRetry(debateRoomId, now);
            log.error("토론 미디어 reconcile 처리에 실패했습니다. roomId={}", debateRoomId, exception);
          }
        });
  }

  private boolean isActive(DebateRoomSession session) {
    return DebateRoomSession.STATUS_WAITING.equals(session.getStatus())
        || DebateRoomSession.STATUS_PREPARING.equals(session.getStatus())
        || DebateRoomSession.STATUS_IN_PROGRESS.equals(session.getStatus());
  }

  private void scheduleRetry(Long debateRoomId, Instant now) {
    RetryBackoff retryBackoff =
        retryBackoffs.compute(
            debateRoomId,
            (ignored, previous) -> {
              int failures = previous == null ? 1 : previous.failureCount() + 1;
              long delayMillis = Math.min(5_000L, 500L << Math.min(failures - 1, 3));
              return new RetryBackoff(failures, now.plusMillis(delayMillis));
            });
    synchronizer.scheduleAt(debateRoomId, retryBackoff.retryAt().toEpochMilli());
  }

  private record RetryBackoff(int failureCount, Instant retryAt) {}
}
