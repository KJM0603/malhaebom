package com.ssafy.MalhaeBom.debate.dto.response;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class WaitingRoomStateResTests {

    @Test
    void exposesSlotSpeechTimeAndTeamRemainingTime() {
        DebateRoomSession session = DebateRoomSession.builder()
            .debateRoomId(10L)
            .status(DebateRoomSession.STATUS_WAITING)
            .steps(List.of(
                DebateRoomSession.Step.builder()
                    .order(1)
                    .side("pro")
                    .label("찬성 입론")
                    .seconds(60L)
                    .build(),
                DebateRoomSession.Step.builder()
                    .order(1)
                    .side("con")
                    .label("반대 입론")
                    .seconds(60L)
                    .build(),
                DebateRoomSession.Step.builder()
                    .order(2)
                    .side("pro")
                    .label("찬성 반론")
                    .seconds(30L)
                    .build()))
            .roleAssignments(List.of(
                DebateRoomSession.RoleAssignment.builder()
                    .stepOrder(1)
                    .side("pro")
                    .roleLabel("찬성 입론")
                    .userId(1L)
                    .build(),
                DebateRoomSession.RoleAssignment.builder()
                    .stepOrder(1)
                    .side("con")
                    .roleLabel("반대 입론")
                    .userId(2L)
                    .build(),
                DebateRoomSession.RoleAssignment.builder()
                    .stepOrder(2)
                    .side("pro")
                    .roleLabel("찬성 반론")
                    .userId(1L)
                    .build()))
            .build();

        WaitingRoomStateRes state = WaitingRoomStateRes.of(session);

        assertThat(state.getTeamTotalTimeSeconds())
            .containsExactlyInAnyOrderEntriesOf(Map.of("pro", 90, "con", 60));
        assertThat(state.getRemainingTeamTimeSeconds())
            .containsExactlyInAnyOrderEntriesOf(Map.of("pro", 90, "con", 60));
        assertThat(state.getSlots())
            .extracting(WaitingRoomStateRes.Slot::getSpeechSeconds)
            .containsExactly(60, 60, 30);
    }
}
