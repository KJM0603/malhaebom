package com.ssafy.MalhaeBom.livekit;

/** LiveKit 방에 입장하는 사용자의 미디어 권한 유형. */
public enum ParticipantType {
  PARTICIPANT,
  SPECTATOR,
  /** 그룹 담당 교사. 토론 중 일시정지 안내를 위해 미디어를 송출할 수 있다. */
  TEACHER
}
