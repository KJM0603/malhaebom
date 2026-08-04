package com.ssafy.MalhaeBom.debate.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.repository.RedisDebateScheduleIndexTests.RedisTestApplication;
import com.ssafy.MalhaeBom.debate.service.DebateStageDeadlineSynchronizer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@Tag("redis-integration")
@org.springframework.boot.test.context.SpringBootTest(
    classes = RedisTestApplication.class,
    webEnvironment = org.springframework.boot.test.context.SpringBootTest.WebEnvironment.NONE)
class RedisDebateScheduleIndexTests {

  @Autowired private DebateScheduleIndex scheduleIndex;
  @Autowired private DebateStageDeadlineSynchronizer deadlineSynchronizer;
  @Autowired private StringRedisTemplate redisTemplate;

  @DynamicPropertySource
  static void redisProperties(DynamicPropertyRegistry registry) {
    requireIsolatedRedisAcknowledgement();
    registry.add(
        "spring.data.redis.host",
        () -> requiredSystemProperty("debate.scheduler.redis.host"));
    registry.add(
        "spring.data.redis.port",
        () -> Integer.parseInt(requiredSystemProperty("debate.scheduler.redis.port")));
  }

  @BeforeEach
  @AfterEach
  void deleteScheduleKeys() {
    redisTemplate.delete(RedisDebateScheduleIndex.STAGE_DEADLINE_KEY);
    redisTemplate.delete(RedisDebateScheduleIndex.MEDIA_RECONCILE_KEY);
  }

  @Test
  void findsOnlyDueStagesInScoreOrderAndRespectsLimit() {
    scheduleIndex.scheduleStage(30L, 3_000L);
    scheduleIndex.scheduleStage(10L, 1_000L);
    scheduleIndex.scheduleStage(20L, 2_000L);
    scheduleIndex.scheduleStage(40L, 6_000L);

    assertThat(scheduleIndex.findDueStages(5_000L, 2)).containsExactly(10L, 20L);
    assertThat(scheduleIndex.findDueStages(5_000L, 10)).containsExactly(10L, 20L, 30L);
  }

  @Test
  void returnsEveryRoomWhenSeveralStagesShareTheSameDeadline() {
    scheduleIndex.scheduleStage(1L, 1_000L);
    scheduleIndex.scheduleStage(2L, 1_000L);
    scheduleIndex.scheduleStage(3L, 1_000L);

    assertThat(scheduleIndex.findDueStages(1_000L, 10))
        .containsExactlyInAnyOrder(1L, 2L, 3L);
  }

  @Test
  void overwritesTheDeadlineWhenTheSameRoomIsScheduledAgain() {
    scheduleIndex.scheduleStage(10L, 1_000L);
    scheduleIndex.scheduleStage(10L, 3_000L);

    assertThat(scheduleIndex.findDueStages(2_000L, 10)).isEmpty();
    assertThat(scheduleIndex.findDueStages(3_000L, 10)).containsExactly(10L);
    assertThat(redisTemplate.opsForZSet().size(RedisDebateScheduleIndex.STAGE_DEADLINE_KEY))
        .isEqualTo(1L);
  }

  @Test
  void removesScheduledAndMissingRoomsIdempotently() {
    scheduleIndex.scheduleStage(10L, 1_000L);

    scheduleIndex.removeStage(10L);
    scheduleIndex.removeStage(10L);

    assertThat(scheduleIndex.findDueStages(1_000L, 10)).isEmpty();
  }

  @Test
  void listsEveryScheduledRoomForIntegrityRepair() {
    scheduleIndex.scheduleStage(30L, 3_000L);
    scheduleIndex.scheduleStage(10L, 1_000L);
    scheduleIndex.scheduleStage(20L, 2_000L);

    assertThat(scheduleIndex.findAllStageIds()).containsExactly(10L, 20L, 30L);
  }

  @Test
  void findsOnlyDueMediaReconcilesInScoreOrderAndRespectsLimit() {
    scheduleIndex.scheduleMediaReconcile(30L, 3_000L);
    scheduleIndex.scheduleMediaReconcile(10L, 1_000L);
    scheduleIndex.scheduleMediaReconcile(20L, 2_000L);
    scheduleIndex.scheduleMediaReconcile(40L, 6_000L);

    assertThat(scheduleIndex.findDueMediaReconciles(5_000L, 2)).containsExactly(10L, 20L);
    assertThat(scheduleIndex.findDueMediaReconciles(5_000L, 10))
        .containsExactly(10L, 20L, 30L);
  }

  @Test
  void overwritesAndRemovesMediaReconcileScheduleIdempotently() {
    scheduleIndex.scheduleMediaReconcile(10L, 1_000L);
    scheduleIndex.scheduleMediaReconcile(10L, 3_000L);

    assertThat(scheduleIndex.findDueMediaReconciles(2_000L, 10)).isEmpty();
    assertThat(scheduleIndex.findDueMediaReconciles(3_000L, 10)).containsExactly(10L);
    assertThat(redisTemplate.opsForZSet().size(RedisDebateScheduleIndex.MEDIA_RECONCILE_KEY))
        .isEqualTo(1L);

    scheduleIndex.removeMediaReconcile(10L);
    scheduleIndex.removeMediaReconcile(10L);

    assertThat(scheduleIndex.findDueMediaReconciles(Long.MAX_VALUE, 10)).isEmpty();
  }

  @Test
  void listsEveryMediaReconcileRoomForIntegrityRepair() {
    scheduleIndex.scheduleMediaReconcile(30L, 3_000L);
    scheduleIndex.scheduleMediaReconcile(10L, 1_000L);
    scheduleIndex.scheduleMediaReconcile(20L, 2_000L);

    assertThat(scheduleIndex.findAllMediaReconcileIds()).containsExactly(10L, 20L, 30L);
  }

  @Test
  void synchronizesTheDeadlineAcrossSpeechPauseAndResume() {
    DebateRoomSession session = DebateRoomSession.builder().debateRoomId(10L).build();
    session.beginSpeech(60, 0L);

    deadlineSynchronizer.synchronize(session);

    assertThat(scheduleIndex.findDueStages(60_000L, 10)).containsExactly(10L);

    session.pause(1_000L);
    deadlineSynchronizer.synchronize(session);

    assertThat(scheduleIndex.findDueStages(Long.MAX_VALUE, 10)).isEmpty();

    session.resume(2_000L);
    deadlineSynchronizer.synchronize(session);

    assertThat(scheduleIndex.findDueStages(60_000L, 10)).isEmpty();
    assertThat(scheduleIndex.findDueStages(61_000L, 10)).containsExactly(10L);
  }

  private static String requiredSystemProperty(String propertyName) {
    String value = System.getProperty(propertyName);
    if (value == null || value.isBlank()) {
      throw new IllegalStateException(propertyName + " must point to an isolated Redis.");
    }
    return value;
  }

  private static void requireIsolatedRedisAcknowledgement() {
    String acknowledgement = requiredSystemProperty("debate.scheduler.redis.flush-ack");
    if (!"ISOLATED_REDIS_ONLY".equals(acknowledgement)) {
      throw new IllegalStateException(
          "debate.scheduler.redis.flush-ack=ISOLATED_REDIS_ONLY is required.");
    }
  }

  @SpringBootConfiguration
  @Import({RedisDebateScheduleIndex.class, DebateStageDeadlineSynchronizer.class})
  @ImportAutoConfiguration(DataRedisAutoConfiguration.class)
  static class RedisTestApplication {}
}
