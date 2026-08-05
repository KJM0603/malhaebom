package com.ssafy.MalhaeBom.debate.repository;

import java.util.List;

/**
 * 토론 단계 만료와 LiveKit 정책 재조정 시각을 조회하기 위한 파생 인덱스다.
 *
 * <p>조회 결과는 전환 후보일 뿐이며 실제 전환 여부는 {@code DebateRoomSession}을 다시 읽어
 * 검증해야 한다.
 */
public interface DebateScheduleIndex {

  void scheduleStage(long debateRoomId, long stageEndsAtEpochMillis);

  void removeStage(long debateRoomId);

  List<Long> findDueStages(long nowEpochMillis, int limit);

  List<Long> findAllStageIds();

  void scheduleMediaReconcile(long debateRoomId, long nextReconcileAtEpochMillis);

  void removeMediaReconcile(long debateRoomId);

  List<Long> findDueMediaReconciles(long nowEpochMillis, int limit);

  List<Long> findAllMediaReconcileIds();
}
