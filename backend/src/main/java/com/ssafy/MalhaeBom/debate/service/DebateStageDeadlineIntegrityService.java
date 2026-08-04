package com.ssafy.MalhaeBom.debate.service;

import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomSessionRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateScheduleIndex;
import java.util.LinkedHashSet;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/** 권위 세션과 stage deadline 파생 인덱스를 저빈도 전체 점검으로 복구한다. */
@Service
@RequiredArgsConstructor
@Slf4j
public class DebateStageDeadlineIntegrityService {

  private final DebateRoomSessionRepository sessionRepository;
  private final DebateScheduleIndex scheduleIndex;
  private final DebateStageDeadlineSynchronizer synchronizer;
  private final DebateRoomLockRegistry roomLockRegistry;

  public void synchronizeAll() {
    Set<Long> candidateRoomIds = new LinkedHashSet<>();
    try {
      for (DebateRoomSession listedSession : sessionRepository.findAll()) {
        if (listedSession != null) {
          candidateRoomIds.add(listedSession.getDebateRoomId());
        }
      }
    } catch (RuntimeException exception) {
      log.error("토론 단계 deadline integrity scan에서 세션 조회에 실패했습니다.", exception);
      return;
    }

    try {
      candidateRoomIds.addAll(scheduleIndex.findAllStageIds());
    } catch (RuntimeException exception) {
      log.error("토론 단계 deadline integrity scan에서 인덱스 조회에 실패했습니다.", exception);
    }

    for (Long debateRoomId : candidateRoomIds) {
      if (debateRoomId == null) {
        continue;
      }
      roomLockRegistry.withLock(
          debateRoomId,
          () -> {
            try {
              DebateRoomSession session = sessionRepository.findById(debateRoomId).orElse(null);
              if (session == null) {
                synchronizer.remove(debateRoomId);
              } else {
                synchronizer.synchronize(session);
              }
            } catch (RuntimeException exception) {
              log.error(
                  "토론 단계 deadline integrity 복구에 실패했습니다. roomId={}",
                  debateRoomId,
                  exception);
            }
          });
    }
  }
}
