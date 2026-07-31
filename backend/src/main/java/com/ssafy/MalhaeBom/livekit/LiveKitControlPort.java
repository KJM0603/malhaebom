package com.ssafy.MalhaeBom.livekit;

import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import java.util.LinkedHashSet;
import java.util.Set;

/** 토론 상태를 LiveKit 참가자 권한으로 반영하는 포트. */
public interface LiveKitControlPort {

  /**
   * 지정된 사용자들의 현재 토론 상태 권한을 반영한다.
   *
   * @return 연결은 되어 있지만 제어에 실패한 사용자와 현재 LiveKit 방에 없는 사용자의 구분 결과
   */
  Result apply(DebateRoomSession session, Set<Long> userIds);

  record Result(Set<Long> failedUserIds, Set<Long> disconnectedUserIds) {

    public Result {
      failedUserIds = Set.copyOf(failedUserIds);
      disconnectedUserIds = Set.copyOf(disconnectedUserIds);
    }

    public static Result success() {
      return new Result(Set.of(), Set.of());
    }

    public Set<Long> retryUserIds() {
      Set<Long> retryUserIds = new LinkedHashSet<>(failedUserIds);
      retryUserIds.addAll(disconnectedUserIds);
      return retryUserIds;
    }
  }
}
