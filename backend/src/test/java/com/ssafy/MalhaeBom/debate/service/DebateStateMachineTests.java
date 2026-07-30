package com.ssafy.MalhaeBom.debate.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.dto.response.DebateRoomStateEventType;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class DebateStateMachineTests {

    private final DebateStateMachine stateMachine = new DebateStateMachine();

    @Test
    void startsAllSpeakersInTheSameStageAfterPreparation() {
        DebateRoomSession session = session();
        session.beginPreparing(1, stateMachine.speakerIds(session, 1), 5, 0L);

        DebateStateMachine.Transition beforeEnd =
            stateMachine.advance(session, Instant.ofEpochMilli(4_999L));
        assertThat(beforeEnd.changed()).isFalse();

        DebateStateMachine.Transition transition =
            stateMachine.advance(session, Instant.ofEpochMilli(5_000L));

        assertThat(transition.eventType()).isEqualTo(DebateRoomStateEventType.TURN_STARTED);
        assertThat(session.getStatus()).isEqualTo(DebateRoomSession.STATUS_IN_PROGRESS);
        assertThat(session.getCurrentSpeakerIds()).containsExactly(10L, 20L);
        assertThat(session.getRemainingStageTimeSeconds()).isEqualTo(2);
    }

    @Test
    void usesBetweenPreparationAndFinishesAfterTheLastStage() {
        DebateRoomSession session = session();
        session.beginPreparing(1, stateMachine.speakerIds(session, 1), 5, 0L);
        stateMachine.advance(session, Instant.ofEpochMilli(5_000L));

        DebateStateMachine.Transition betweenStages =
            stateMachine.advance(session, Instant.ofEpochMilli(7_000L));
        assertThat(betweenStages.eventType()).isEqualTo(DebateRoomStateEventType.DEBATE_PREPARING);
        assertThat(session.getCurrentStageOrder()).isEqualTo(2);
        assertThat(session.getRemainingStageTimeSeconds()).isEqualTo(1);

        DebateStateMachine.Transition secondStage =
            stateMachine.advance(session, Instant.ofEpochMilli(8_000L));
        assertThat(secondStage.eventType()).isEqualTo(DebateRoomStateEventType.TURN_STARTED);

        DebateStateMachine.Transition finished =
            stateMachine.advance(session, Instant.ofEpochMilli(11_000L));
        assertThat(finished.eventType()).isEqualTo(DebateRoomStateEventType.DEBATE_FINISHED);
        assertThat(session.getStatus()).isEqualTo(DebateRoomSession.STATUS_FINISHED);
        assertThat(session.getCurrentSpeakerIds()).isEmpty();
    }

    @Test
    void allowsManualAdvanceBeforeTheCurrentStageTimerExpires() {
        DebateRoomSession session = session();
        session.beginPreparing(1, stateMachine.speakerIds(session, 1), 0, 5_000L);
        session.beginSpeech(2, 5_000L);

        DebateStateMachine.Transition transition =
            stateMachine.advanceManually(session, Instant.ofEpochMilli(5_500L));

        assertThat(transition.eventType()).isEqualTo(DebateRoomStateEventType.DEBATE_PREPARING);
        assertThat(session.getCurrentStageOrder()).isEqualTo(2);
        assertThat(session.getStatus()).isEqualTo(DebateRoomSession.STATUS_PREPARING);
    }

    private DebateRoomSession session() {
        return DebateRoomSession.builder()
            .debateRoomId(10L)
            .debateType("minsa")
            .status(DebateRoomSession.STATUS_WAITING)
            .prepBetweenEnabled(true)
            .prepBetweenSeconds(1L)
            .steps(List.of(
                DebateRoomSession.Step.builder()
                    .order(1)
                    .side("pro")
                    .label("찬성 입론")
                    .seconds(2L)
                    .build(),
                DebateRoomSession.Step.builder()
                    .order(1)
                    .side("con")
                    .label("반대 입론")
                    .seconds(2L)
                    .build(),
                DebateRoomSession.Step.builder()
                    .order(2)
                    .side("pro")
                    .label("찬성 반론")
                    .seconds(3L)
                    .build()))
            .roleAssignments(List.of(
                DebateRoomSession.RoleAssignment.builder()
                    .stepOrder(1)
                    .side("pro")
                    .roleLabel("찬성 입론")
                    .userId(10L)
                    .build(),
                DebateRoomSession.RoleAssignment.builder()
                    .stepOrder(1)
                    .side("con")
                    .roleLabel("반대 입론")
                    .userId(20L)
                    .build(),
                DebateRoomSession.RoleAssignment.builder()
                    .stepOrder(2)
                    .side("pro")
                    .roleLabel("찬성 반론")
                    .userId(10L)
                    .build()))
            .build();
    }
}
