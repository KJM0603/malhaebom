package com.ssafy.MalhaeBom.debate.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class DebateRoomSessionTests {

    @Test
    void advancesStateVersionForEachPublishedStateChange() {
        DebateRoomSession session =
            DebateRoomSession.builder()
                .debateRoomId(10L)
                .status(DebateRoomSession.STATUS_WAITING)
                .build();

        assertThat(session.getStateVersion()).isZero();
        assertThat(session.advanceStateVersion()).isEqualTo(1L);
        assertThat(session.advanceStateVersion()).isEqualTo(2L);
        assertThat(session.getStateVersion()).isEqualTo(2L);
    }

    @Test
    void assignsDifferentUsersToDifferentSlotsInTheSameStage() {
        DebateRoomSession session =
            DebateRoomSession.builder()
                .debateRoomId(10L)
                .status(DebateRoomSession.STATUS_WAITING)
                .roleAssignments(List.of(
                    DebateRoomSession.RoleAssignment.builder()
                        .stepOrder(1)
                        .side(DebateRoomSession.SIDE_PRO)
                        .roleLabel("찬성 입론")
                        .build(),
                    DebateRoomSession.RoleAssignment.builder()
                        .stepOrder(1)
                        .side(DebateRoomSession.SIDE_CON)
                        .roleLabel("반대 입론")
                        .build()))
                .build();

        session.enter(1L, "첫 번째 사용자");
        session.enter(2L, "두 번째 사용자");
        session.selectSlot(1L, 1);
        session.selectSlot(2L, 1);

        assertThat(session.getRoleAssignments())
            .extracting(DebateRoomSession.RoleAssignment::getUserId)
            .containsExactly(1L, 2L);
    }
}
