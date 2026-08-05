package com.ssafy.MalhaeBom.debate.service;

import java.util.function.Supplier;
import org.springframework.stereotype.Component;

/** 대기실 변경, 시작, 단계 전환, 미디어 재동기화를 방 단위로 직렬화하는 고정 크기 striped lock registry. */
@Component
public class DebateRoomLockRegistry {

  private static final int STRIPE_COUNT = 256;
  private final Object[] locks = new Object[STRIPE_COUNT];

  public DebateRoomLockRegistry() {
    for (int index = 0; index < locks.length; index++) {
      locks[index] = new Object();
    }
  }

  public <T> T withLock(Long debateRoomId, Supplier<T> action) {
    synchronized (locks[stripeIndex(debateRoomId)]) {
      return action.get();
    }
  }

  public void withLock(Long debateRoomId, Runnable action) {
    synchronized (locks[stripeIndex(debateRoomId)]) {
      action.run();
    }
  }

  private int stripeIndex(Long debateRoomId) {
    return Math.floorMod(Long.hashCode(debateRoomId), locks.length);
  }
}
