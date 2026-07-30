package com.ssafy.MalhaeBom.debate.domain;

import static org.assertj.core.api.Assertions.assertThat;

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
}
