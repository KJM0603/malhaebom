package com.ssafy.MalhaeBom.debate.service;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/** 만료된 준비/발언 단계를 감지해 Redis 상태와 STOMP snapshot을 갱신한다. */
@Service
@RequiredArgsConstructor
public class DebateStateScheduler {

    private final DebateStageTransitionService transitionService;

    @Scheduled(fixedDelayString = "${debate.state.scheduler-delay-ms:500}")
    public void advanceExpiredStages() {
        transitionService.advanceExpiredStages();
    }
}
