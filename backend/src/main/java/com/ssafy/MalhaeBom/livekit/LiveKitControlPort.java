package com.ssafy.MalhaeBom.livekit;

import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import java.util.Set;

/** 토론 상태를 LiveKit 참가자 권한으로 반영하는 포트. */
public interface LiveKitControlPort {

  /**
   * 지정된 사용자들의 현재 토론 상태 권한을 반영한다.
   *
   * @return 반영에 실패한 사용자 ID 집합
   */
  Set<Long> apply(DebateRoomSession session, Set<Long> userIds);
}
