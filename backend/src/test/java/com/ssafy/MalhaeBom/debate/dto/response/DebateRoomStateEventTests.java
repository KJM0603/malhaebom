package com.ssafy.MalhaeBom.debate.dto.response;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class DebateRoomStateEventTests {

    @Test
    void wrapsFullStateWithEventMetadata() {
        WaitingRoomStateRes state =
            WaitingRoomStateRes.builder()
                .debateRoomId(10L)
                .status("IN_PROGRESS")
                .stateVersion(7L)
                .currentStageOrder(2)
                .currentSpeakerIds(List.of("3", "5"))
                .remainingStageTimeSeconds(60)
                .stageElapsedSeconds(0)
                .stageEndsAt(Instant.parse("2026-07-30T15:01:00Z"))
                .build();

        DebateRoomStateEvent event =
            DebateRoomStateEvent.of(DebateRoomStateEventType.TURN_STARTED, state);

        assertThat(event.getEventId()).isNotBlank();
        assertThat(event.getType()).isEqualTo(DebateRoomStateEventType.TURN_STARTED);
        assertThat(event.getDebateRoomId()).isEqualTo(10L);
        assertThat(event.getStateVersion()).isEqualTo(7L);
        assertThat(event.getOccurredAt()).isNotNull();
        assertThat(event.getServerNow()).isNotNull();
        assertThat(event.getMessage()).isNull();
        assertThat(event.getState()).isSameAs(state);
        assertThat(event.getState().getCurrentSpeakerIds()).containsExactly("3", "5");
    }
}
