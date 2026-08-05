package com.ssafy.MalhaeBom.debate.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/** 만료된 준비/발언 단계를 감지해 Redis 상태와 STOMP snapshot을 갱신한다. */
@Service
public class DebateStateScheduler {

    private final DebateStageTransitionService transitionService;
    private final DebateStageDeadlineIntegrityService integrityService;
    private final int batchSize;

    public DebateStateScheduler(
        DebateStageTransitionService transitionService,
        DebateStageDeadlineIntegrityService integrityService,
        @Value("${debate.state.scheduler-batch-size:100}") int batchSize) {
        if (batchSize <= 0) {
            throw new IllegalArgumentException("batch size must be greater than zero");
        }
        this.transitionService = transitionService;
        this.integrityService = integrityService;
        this.batchSize = batchSize;
    }

    @Scheduled(fixedDelayString = "${debate.state.scheduler-delay-ms:500}")
    public void advanceExpiredStages() {
        transitionService.advanceExpiredStages(batchSize);
    }

    @Scheduled(
        fixedDelayString = "${debate.state.integrity-scan-delay-ms:60000}",
        initialDelayString = "${debate.state.integrity-scan-initial-delay-ms:60000}")
    public void synchronizeStageDeadlineIndex() {
        integrityService.synchronizeAll();
    }
}
