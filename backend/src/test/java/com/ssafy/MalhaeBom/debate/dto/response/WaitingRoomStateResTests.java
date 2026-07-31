package com.ssafy.MalhaeBom.debate.dto.response;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class WaitingRoomStateResTests {

    @Test
    void preservesLargeUserIdsAsStrings() {
        long hostUserId = 5_606_551_702_550_742_988L;
        long participantUserId = 1_670_529_236_041_400_111L;
        DebateRoomSession session = DebateRoomSession.builder()
            .debateRoomId(10L)
            .hostUserId(hostUserId)
            .status(DebateRoomSession.STATUS_IN_PROGRESS)
            .currentSpeakerIds(List.of(participantUserId))
            .steps(List.of(
                DebateRoomSession.Step.builder()
                    .order(1)
                    .side("con")
                    .label("반대 입론")
                    .seconds(60L)
                    .build()))
            .roleAssignments(List.of(
                DebateRoomSession.RoleAssignment.builder()
                    .stepOrder(1)
                    .side("con")
                    .roleLabel("반대 입론")
                    .userId(participantUserId)
                    .build()))
            .members(List.of(
                DebateRoomSession.Member.builder()
                    .userId(hostUserId)
                    .userName("방장")
                    .role(DebateRoomSession.ROLE_SPECTATOR)
                    .build(),
                DebateRoomSession.Member.builder()
                    .userId(participantUserId)
                    .userName("참여자")
                    .role(DebateRoomSession.ROLE_PARTICIPANT)
                    .team("con")
                    .build()))
            .build();

        WaitingRoomStateRes state = WaitingRoomStateRes.of(session);

        assertThat(state.getHostUserId()).isEqualTo("5606551702550742988");
        assertThat(state.getCurrentSpeakerIds()).containsExactly("1670529236041400111");
        assertThat(state.getParticipants())
            .extracting(WaitingRoomStateRes.Participant::getUserId)
            .containsExactly("1670529236041400111");
        assertThat(state.getSpectators())
            .extracting(WaitingRoomStateRes.Spectator::getUserId)
            .containsExactly("5606551702550742988");
        assertThat(state.getSlots())
            .extracting(WaitingRoomStateRes.Slot::getOccupantUserId)
            .containsExactly("1670529236041400111");
    }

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
