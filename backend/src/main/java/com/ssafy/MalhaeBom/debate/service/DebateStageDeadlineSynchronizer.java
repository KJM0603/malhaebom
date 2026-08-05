package com.ssafy.MalhaeBom.debate.service;

import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.repository.DebateScheduleIndex;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/** 권위 세션 저장 이후 파생 stage deadline 인덱스를 best-effort로 동기화한다. */
@Service
@RequiredArgsConstructor
@Slf4j
public class DebateStageDeadlineSynchronizer {

  private final DebateScheduleIndex scheduleIndex;

  public void synchronize(DebateRoomSession session) {
    long debateRoomId = session.getDebateRoomId();
    try {
      if (hasActiveDeadline(session)) {
        scheduleIndex.scheduleStage(debateRoomId, session.getStageEndsAtEpochMillis());
      } else {
        scheduleIndex.removeStage(debateRoomId);
      }
    } catch (RuntimeException exception) {
      log.error("토론 단계 deadline 인덱스 동기화에 실패했습니다. roomId={}", debateRoomId, exception);
    }
  }

  public void remove(long debateRoomId) {
    try {
      scheduleIndex.removeStage(debateRoomId);
    } catch (RuntimeException exception) {
      log.error("토론 단계 deadline 인덱스 제거에 실패했습니다. roomId={}", debateRoomId, exception);
    }
  }

  public void scheduleAt(long debateRoomId, long dueAtEpochMillis) {
    try {
      scheduleIndex.scheduleStage(debateRoomId, dueAtEpochMillis);
    } catch (RuntimeException exception) {
      log.error(
          "토론 단계 deadline 인덱스 예약에 실패했습니다. roomId={}, dueAt={}",
          debateRoomId,
          dueAtEpochMillis,
          exception);
    }
  }

  private boolean hasActiveDeadline(DebateRoomSession session) {
    return !session.isPaused()
        && session.getStageEndsAtEpochMillis() != null
        && (DebateRoomSession.STATUS_PREPARING.equals(session.getStatus())
            || DebateRoomSession.STATUS_IN_PROGRESS.equals(session.getStatus()));
  }
}
