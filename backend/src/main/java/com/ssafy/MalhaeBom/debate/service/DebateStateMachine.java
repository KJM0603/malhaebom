package com.ssafy.MalhaeBom.debate.service;

import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.dto.response.DebateRoomStateEventType;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/** Redis 세션의 토론 단계 전환만 결정하는 순수 상태 머신. 저장과 브로드캐스트는 호출자가 담당한다. */
@Service
public class DebateStateMachine {

    public Transition advance(DebateRoomSession session, Instant now) {
        if (!isDue(session, now)) {
            return Transition.unchanged();
        }

        if (DebateRoomSession.STATUS_PREPARING.equals(session.getStatus())) {
            session.beginSpeech(stageSeconds(session, session.getCurrentStageOrder()), now.toEpochMilli());
            return Transition.of(DebateRoomStateEventType.TURN_STARTED);
        }

        return advanceAfterSpeech(session, now);
    }

    public Transition advanceManually(DebateRoomSession session, Instant now) {
        if (!DebateRoomSession.STATUS_IN_PROGRESS.equals(session.getStatus())
            || session.isPaused()) {
            return Transition.unchanged();
        }

        return advanceAfterSpeech(session, now);
    }

    private Transition advanceAfterSpeech(DebateRoomSession session, Instant now) {

        Integer nextStageOrder = nextStageOrder(session, session.getCurrentStageOrder());
        if (nextStageOrder == null) {
            session.finish();
            return Transition.of(DebateRoomStateEventType.DEBATE_FINISHED);
        }

        List<Long> speakerIds = speakerIds(session, nextStageOrder);
        int preparationSeconds = preparationSecondsBefore(session, nextStageOrder);

        if (preparationSeconds > 0) {
            session.beginPreparing(
                nextStageOrder, speakerIds, preparationSeconds, now.toEpochMilli());
            return Transition.of(DebateRoomStateEventType.DEBATE_PREPARING);
        }

        session.beginPreparing(nextStageOrder, speakerIds, 0, now.toEpochMilli());
        session.beginSpeech(stageSeconds(session, nextStageOrder), now.toEpochMilli());
        return Transition.of(DebateRoomStateEventType.TURN_STARTED);
    }

    public int stageSeconds(DebateRoomSession session, Integer stageOrder) {
        if (stageOrder == null) {
            throw new IllegalStateException("현재 발언 단계가 없습니다.");
        }

        return Math.toIntExact(
            session.getSteps().stream()
                .filter(step -> step.getOrder() == stageOrder)
                .mapToLong(DebateRoomSession.Step::getSeconds)
                .max()
                .orElseThrow(() -> new IllegalStateException("발언 단계 설정이 없습니다.")));
    }

    public List<Long> speakerIds(DebateRoomSession session, int stageOrder) {
        return session.getRoleAssignments().stream()
            .filter(slot -> slot.getStepOrder() == stageOrder)
            .map(DebateRoomSession.RoleAssignment::getUserId)
            .filter(Objects::nonNull)
            .distinct()
            .collect(Collectors.toList());
    }

    private boolean isDue(DebateRoomSession session, Instant now) {
        if (session.isPaused()) {
            return false;
        }
        if (!DebateRoomSession.STATUS_PREPARING.equals(session.getStatus())
            && !DebateRoomSession.STATUS_IN_PROGRESS.equals(session.getStatus())) {
            return false;
        }
        Long stageEndsAt = session.getStageEndsAtEpochMillis();
        return stageEndsAt != null && now.toEpochMilli() >= stageEndsAt;
    }

    private Integer nextStageOrder(DebateRoomSession session, Integer currentStageOrder) {
        if (currentStageOrder == null) {
            return null;
        }

        return session.getSteps().stream()
            .map(DebateRoomSession.Step::getOrder)
            .distinct()
            .sorted()
            .filter(order -> order > currentStageOrder)
            .findFirst()
            .orElse(null);
    }

    /** Returns the preparation time before an existing next stage. */
    int preparationSecondsBefore(DebateRoomSession session, int nextStageOrder) {
        Integer lastStageOrder = session.getSteps().stream()
            .map(DebateRoomSession.Step::getOrder)
            .distinct()
            .max(Integer::compareTo)
            .orElse(null);

        if (Objects.equals(lastStageOrder, nextStageOrder) && session.isPrepFinalEnabled()) {
            return Math.toIntExact(session.getPrepFinalSeconds());
        }
        return session.isPrepBetweenEnabled()
            ? Math.toIntExact(session.getPrepBetweenSeconds())
            : 0;
    }

    public record Transition(boolean changed, DebateRoomStateEventType eventType) {
        public static Transition unchanged() {
            return new Transition(false, null);
        }

        public static Transition of(DebateRoomStateEventType eventType) {
            return new Transition(true, eventType);
        }
    }
}
