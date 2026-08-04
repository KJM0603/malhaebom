package com.ssafy.MalhaeBom.debate.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.ssafy.MalhaeBom.debate.repository.DebateScheduleIndex;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class DebateMediaReconcileSynchronizerTests {

  private static final Instant NOW = Instant.parse("2026-08-04T00:00:00Z");

  private final DebateScheduleIndex scheduleIndex = mock(DebateScheduleIndex.class);
  private final DebateMediaReconcileProperties properties =
      new DebateMediaReconcileProperties(5_000L, 100);
  private final DebateMediaReconcileSynchronizer synchronizer =
      new DebateMediaReconcileSynchronizer(
          scheduleIndex, properties, Clock.fixed(NOW, ZoneOffset.UTC));

  @Test
  void registersAnActivatedRoomAtItsDeterministicStaggeredTime() {
    synchronizer.register(10L);

    long delayMillis = synchronizer.staggerDelayMillis(10L);
    assertThat(delayMillis).isBetween(0L, 4_999L);
    verify(scheduleIndex)
        .scheduleMediaReconcile(10L, NOW.toEpochMilli() + delayMillis);
  }

  @Test
  void schedulesTheNextReconcileFromTheCompletedTick() {
    synchronizer.scheduleNext(10L, NOW);

    verify(scheduleIndex).scheduleMediaReconcile(10L, NOW.plusMillis(5_000L).toEpochMilli());
  }

  @Test
  void removesTheRoomFromTheDerivedIndex() {
    synchronizer.remove(10L);

    verify(scheduleIndex).removeMediaReconcile(10L);
  }

  @Test
  void doesNotFailTheAuthoritativeFlowWhenTheDerivedIndexIsUnavailable() {
    doThrow(new IllegalStateException("redis unavailable"))
        .when(scheduleIndex)
        .scheduleMediaReconcile(10L, NOW.plusMillis(5_000L).toEpochMilli());

    assertThatCode(() -> synchronizer.scheduleNext(10L, NOW)).doesNotThrowAnyException();
  }
}
