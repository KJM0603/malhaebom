package com.ssafy.MalhaeBom.debate.service;

import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.dto.response.DebateRoomStateEventType;
import com.ssafy.MalhaeBom.debate.dto.response.WaitingRoomStateRes;
import com.ssafy.MalhaeBom.livekit.exception.LiveKitControlException;
import com.ssafy.MalhaeBom.livekit.LiveKitControlPort;
import java.util.LinkedHashSet;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/** LiveKit 권한 반영과 참가자 단위 재시도를 담당한다. */
@Slf4j
@Service
public class DebateControlExecutor {

  private static final int MAX_ATTEMPTS = 3;
  private static final long RETRY_DELAY_MILLIS = 100L;

  private final LiveKitControlPort controlPort;
  private final DebateRoomStatePublisher statePublisher;

  public DebateControlExecutor(
      LiveKitControlPort controlPort, DebateRoomStatePublisher statePublisher) {
    this.controlPort = controlPort;
    this.statePublisher = statePublisher;
  }

  public void applyOrThrow(DebateRoomSession target, DebateRoomSession previous) {
    if (!apply(target, previous)) {
      throw new LiveKitControlException("LiveKit 참가자 권한 반영에 실패했습니다.");
    }
  }

  public boolean apply(DebateRoomSession target, DebateRoomSession previous) {
    Set<Long> pendingUserIds = controlledUserIds(target);
    if (pendingUserIds.isEmpty()) {
      return true;
    }

    for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
      Set<Long> failedUserIds;
      try {
        failedUserIds = new LinkedHashSet<>(controlPort.apply(target, pendingUserIds));
      } catch (RuntimeException exception) {
        log.warn(
            "LiveKit 권한 반영 시도 실패 roomId={}, attempt={}",
            target.getDebateRoomId(),
            attempt,
            exception);
        failedUserIds = new LinkedHashSet<>(pendingUserIds);
      }

      if (failedUserIds.isEmpty()) {
        return true;
      }
      pendingUserIds = failedUserIds;

      if (attempt < MAX_ATTEMPTS) {
        statePublisher.publish(
            DebateRoomStateEventType.CONTROL_RETRYING, WaitingRoomStateRes.of(previous));
        sleepBeforeRetry();
      }
    }

    statePublisher.publish(
        DebateRoomStateEventType.CONTROL_FAILED, WaitingRoomStateRes.of(previous));
    return false;
  }

  private Set<Long> controlledUserIds(DebateRoomSession session) {
    Set<Long> ids = new LinkedHashSet<>();
    session.getMembers().stream()
        .filter(member -> DebateRoomSession.ROLE_PARTICIPANT.equals(member.getRole()))
        .map(DebateRoomSession.Member::getUserId)
        .forEach(ids::add);
    return ids;
  }

  private void sleepBeforeRetry() {
    try {
      Thread.sleep(RETRY_DELAY_MILLIS);
    } catch (InterruptedException exception) {
      Thread.currentThread().interrupt();
      throw new LiveKitControlException("LiveKit 재시도 중 인터럽트가 발생했습니다.", exception);
    }
  }
}
