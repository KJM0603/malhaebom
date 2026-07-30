package com.ssafy.MalhaeBom.debate.service;

import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.dto.response.WaitingRoomStateRes;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomSessionRepository;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/** 만료된 준비/발언 단계를 감지해 Redis 상태와 STOMP snapshot을 갱신한다. */
@Service
@RequiredArgsConstructor
public class DebateStateScheduler {

    private final DebateRoomSessionRepository sessionRepository;
    private final DebateStateMachine stateMachine;
    private final DebateRoomStatePublisher statePublisher;
    private final ConcurrentMap<Long, Object> roomLocks = new ConcurrentHashMap<>();

    @Scheduled(fixedDelayString = "${debate.state.scheduler-delay-ms:100}")
    public void advanceExpiredStages() {
        Instant now = Instant.now();
        for (DebateRoomSession session : sessionRepository.findAll()) {
            if (!isSchedulable(session, now)) {
                continue;
            }
            Object lock = roomLocks.computeIfAbsent(session.getDebateRoomId(), key -> new Object());
            synchronized (lock) {
                advance(session, now);
            }
        }
    }

    private void advance(DebateRoomSession session, Instant now) {
        DebateStateMachine.Transition transition = stateMachine.advance(session, now);
        if (!transition.changed()) {
            return;
        }

        session.advanceStateVersion();
        sessionRepository.deleteById(session.getDebateRoomId());
        sessionRepository.save(session);
        statePublisher.publish(transition.eventType(), WaitingRoomStateRes.of(session));
    }

    private boolean isSchedulable(DebateRoomSession session, Instant now) {
        if (!DebateRoomSession.STATUS_PREPARING.equals(session.getStatus())
            && !DebateRoomSession.STATUS_IN_PROGRESS.equals(session.getStatus())) {
            return false;
        }
        Long stageEndsAt = session.getStageEndsAtEpochMillis();
        return stageEndsAt != null && stageEndsAt <= now.toEpochMilli();
    }
}
