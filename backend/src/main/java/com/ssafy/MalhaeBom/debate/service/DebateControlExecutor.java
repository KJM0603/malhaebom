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
    return apply(target, previous, controlledUserIds(target), true, true);
  }

  public void reconcileParticipantOrThrow(DebateRoomSession session, Long userId) {
    if (!controlledUserIds(session).contains(userId)) {
      throw new LiveKitControlException("토론 참가자만 미디어 상태를 동기화할 수 있습니다.");
    }
    if (!apply(session, session, Set.of(userId), false, false)) {
      throw new LiveKitControlException("LiveKit 참가자 미디어 상태 동기화에 실패했습니다.");
    }
  }

  /**
   * 현재 Redis 상태의 미디어 정책을 주기적으로 다시 확인한다.
   *
   * <p>클라이언트가 reconcile을 생략하거나 기존 track을 임의로 unmute해도 다음 scheduler tick에서
   * 서버 정책을 다시 적용한다. 연결 이탈이나 일시 실패는 단계 전환을 막지 않고 다음 tick에서 재시도한다.
   *
   * @return 연결된 track 제어에 실패하지 않았으면 {@code true}; 단순 미접속은 성공으로 본다.
   */
  public boolean enforceCurrentPolicy(DebateRoomSession session) {
    Set<Long> userIds = controlledUserIds(session);
    if (userIds.isEmpty()) {
      return true;
    }
    try {
      LiveKitControlPort.Result result = controlPort.apply(session, userIds);
      if (!result.failedUserIds().isEmpty()) {
        log.warn(
            "LiveKit 미디어 정책 주기 검증에 실패했습니다. roomId={}, userIds={}",
            session.getDebateRoomId(),
            result.failedUserIds());
        return false;
      }
      return true;
    } catch (RuntimeException exception) {
      log.warn(
          "LiveKit 미디어 정책 주기 검증 중 예외가 발생했습니다. roomId={}",
          session.getDebateRoomId(),
          exception);
      return false;
    }
  }

  public boolean compensate(DebateRoomSession target, DebateRoomSession previous) {
    return apply(target, previous, controlledUserIds(target), false, true);
  }

  private boolean apply(
      DebateRoomSession target,
      DebateRoomSession previous,
      Set<Long> initialUserIds,
      boolean publishControlEvents,
      boolean ignoreDisconnectedAfterStart) {
    Set<Long> pendingUserIds = new LinkedHashSet<>(initialUserIds);
    if (pendingUserIds.isEmpty()) {
      return true;
    }

    LiveKitControlPort.Result lastResult = LiveKitControlPort.Result.success();
    for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
      try {
        lastResult = controlPort.apply(target, pendingUserIds);
      } catch (RuntimeException exception) {
        log.warn(
            "LiveKit 권한 반영 시도 실패 roomId={}, attempt={}",
            target.getDebateRoomId(),
            attempt,
            exception);
        lastResult = new LiveKitControlPort.Result(pendingUserIds, Set.of());
      }

      if (lastResult.retryUserIds().isEmpty()) {
        return true;
      }
      pendingUserIds = lastResult.retryUserIds();

      if (publishControlEvents && attempt < MAX_ATTEMPTS) {
        statePublisher.publish(
            DebateRoomStateEventType.CONTROL_RETRYING, WaitingRoomStateRes.of(previous));
      }
      if (attempt < MAX_ATTEMPTS) {
        sleepBeforeRetry();
      }
    }

    if (ignoreDisconnectedAfterStart
        && canIgnoreDisconnectedParticipants(target, previous, lastResult)) {
      log.warn(
          "LiveKit에서 이탈한 참가자를 제외하고 토론 단계를 진행합니다. roomId={}, userIds={}",
          target.getDebateRoomId(),
          lastResult.disconnectedUserIds());
      return true;
    }

    if (publishControlEvents) {
      statePublisher.publish(
          DebateRoomStateEventType.CONTROL_FAILED, WaitingRoomStateRes.of(previous));
    }
    return false;
  }

  private boolean canIgnoreDisconnectedParticipants(
      DebateRoomSession target,
      DebateRoomSession previous,
      LiveKitControlPort.Result result) {
    if (!result.failedUserIds().isEmpty() || result.disconnectedUserIds().isEmpty()) {
      return false;
    }
    if (!DebateRoomSession.STATUS_WAITING.equals(previous.getStatus())) {
      return true;
    }
    return result.disconnectedUserIds().stream().allMatch(target::isTeacherSpectator);
  }

  private Set<Long> controlledUserIds(DebateRoomSession session) {
    Set<Long> ids = new LinkedHashSet<>();
    session.getMembers().stream()
        .filter(member -> DebateRoomSession.ROLE_PARTICIPANT.equals(member.getRole()))
        .map(DebateRoomSession.Member::getUserId)
        .forEach(ids::add);
    if (session.getTeacherUserId() != null && !session.isParticipant(session.getTeacherUserId())) {
      ids.add(session.getTeacherUserId());
    }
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
