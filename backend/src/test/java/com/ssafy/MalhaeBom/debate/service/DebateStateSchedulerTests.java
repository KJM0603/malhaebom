package com.ssafy.MalhaeBom.debate.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;

class DebateStateSchedulerTests {

  private final DebateStageTransitionService transitionService =
      mock(DebateStageTransitionService.class);
  private final DebateStageDeadlineIntegrityService integrityService =
      mock(DebateStageDeadlineIntegrityService.class);

  @Test
  void delegatesHotPathAndIntegrityScanSeparately() {
    DebateStateScheduler scheduler =
        new DebateStateScheduler(transitionService, integrityService, 32);

    scheduler.advanceExpiredStages();
    scheduler.synchronizeStageDeadlineIndex();

    verify(transitionService).advanceExpiredStages(32);
    verify(integrityService).synchronizeAll();
  }

  @Test
  void rejectsANonPositiveBatchSize() {
    assertThatThrownBy(() -> new DebateStateScheduler(transitionService, integrityService, 0))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("batch size");
  }
}
