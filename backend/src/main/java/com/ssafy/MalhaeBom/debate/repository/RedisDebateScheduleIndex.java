package com.ssafy.MalhaeBom.debate.repository;

import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

/** Redis ZSET 기반 토론 단계 만료·미디어 재조정 인덱스 구현체다. */
@Repository
@RequiredArgsConstructor
public class RedisDebateScheduleIndex implements DebateScheduleIndex {

  static final String STAGE_DEADLINE_KEY = "debate:schedule:stage-deadline";
  static final String MEDIA_RECONCILE_KEY = "debate:schedule:media-reconcile";

  private final StringRedisTemplate redisTemplate;

  @Override
  public void scheduleStage(long debateRoomId, long stageEndsAtEpochMillis) {
    requirePositiveRoomId(debateRoomId);
    redisTemplate
        .opsForZSet()
        .add(STAGE_DEADLINE_KEY, Long.toString(debateRoomId), stageEndsAtEpochMillis);
  }

  @Override
  public void removeStage(long debateRoomId) {
    requirePositiveRoomId(debateRoomId);
    redisTemplate.opsForZSet().remove(STAGE_DEADLINE_KEY, Long.toString(debateRoomId));
  }

  @Override
  public List<Long> findDueStages(long nowEpochMillis, int limit) {
    if (limit <= 0) {
      throw new IllegalArgumentException("limit must be greater than zero");
    }

    Set<String> members =
        redisTemplate
            .opsForZSet()
            .rangeByScore(STAGE_DEADLINE_KEY, Double.NEGATIVE_INFINITY, nowEpochMillis, 0, limit);
    return toRoomIds(members);
  }

  @Override
  public List<Long> findAllStageIds() {
    return toRoomIds(redisTemplate.opsForZSet().range(STAGE_DEADLINE_KEY, 0, -1));
  }

  @Override
  public void scheduleMediaReconcile(long debateRoomId, long nextReconcileAtEpochMillis) {
    requirePositiveRoomId(debateRoomId);
    redisTemplate
        .opsForZSet()
        .add(
            MEDIA_RECONCILE_KEY,
            Long.toString(debateRoomId),
            nextReconcileAtEpochMillis);
  }

  @Override
  public void removeMediaReconcile(long debateRoomId) {
    requirePositiveRoomId(debateRoomId);
    redisTemplate.opsForZSet().remove(MEDIA_RECONCILE_KEY, Long.toString(debateRoomId));
  }

  @Override
  public List<Long> findDueMediaReconciles(long nowEpochMillis, int limit) {
    if (limit <= 0) {
      throw new IllegalArgumentException("limit must be greater than zero");
    }

    Set<String> members =
        redisTemplate
            .opsForZSet()
            .rangeByScore(
                MEDIA_RECONCILE_KEY,
                Double.NEGATIVE_INFINITY,
                nowEpochMillis,
                0,
                limit);
    return toRoomIds(members);
  }

  @Override
  public List<Long> findAllMediaReconcileIds() {
    return toRoomIds(redisTemplate.opsForZSet().range(MEDIA_RECONCILE_KEY, 0, -1));
  }

  private static void requirePositiveRoomId(long debateRoomId) {
    if (debateRoomId <= 0) {
      throw new IllegalArgumentException("debateRoomId must be greater than zero");
    }
  }

  private static List<Long> toRoomIds(Set<String> members) {
    if (members == null || members.isEmpty()) {
      return List.of();
    }
    return members.stream().map(Long::valueOf).toList();
  }
}
