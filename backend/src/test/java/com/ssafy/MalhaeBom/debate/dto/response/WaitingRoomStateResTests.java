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

    /**
     * 다른 참가자의 아바타를 그리려면 클라이언트가 각자의 profileImageId 를 알아야 한다. 이 값이 빠지면
     * 프론트가 userId 해시로 아바타를 지어내서 사람마다 다른 그림이 보인다.
     */
    @Test
    void exposesProfileImageIdOfEveryMember() {
        DebateRoomSession session = DebateRoomSession.builder()
            .debateRoomId(10L)
            .status(DebateRoomSession.STATUS_WAITING)
            .steps(List.of(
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
                    .side("con")
                    .roleLabel("반대 입론")
                    .userId(2L)
                    .build(),
                DebateRoomSession.RoleAssignment.builder()
                    .stepOrder(2)
                    .side("pro")
                    .roleLabel("찬성 반론")
                    .userId(null)
                    .build()))
            .members(List.of(
                DebateRoomSession.Member.builder()
                    .userId(1L)
                    .userName("관전자")
                    .profileImageId(7)
                    .role(DebateRoomSession.ROLE_SPECTATOR)
                    .build(),
                DebateRoomSession.Member.builder()
                    .userId(2L)
                    .userName("참여자")
                    .profileImageId(3)
                    .role(DebateRoomSession.ROLE_PARTICIPANT)
                    .team("con")
                    .build()))
            .build();

        WaitingRoomStateRes state = WaitingRoomStateRes.of(session);

        assertThat(state.getParticipants())
            .extracting(WaitingRoomStateRes.Participant::getProfileImageId)
            .containsExactly(3);
        assertThat(state.getSpectators())
            .extracting(WaitingRoomStateRes.Spectator::getProfileImageId)
            .containsExactly(7);
        assertThat(state.getSlots())
            .extracting(WaitingRoomStateRes.Slot::getOccupantProfileImageId)
            .containsExactly(3, null);
    }

    /** 이 필드 도입 전에 Redis 에 저장된 세션은 profileImageId 가 null 로 살아난다. 그래도 터지면 안 된다. */
    @Test
    void toleratesMembersWithoutProfileImageId() {
        DebateRoomSession session = DebateRoomSession.builder()
            .debateRoomId(10L)
            .status(DebateRoomSession.STATUS_WAITING)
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
                    .userId(1L)
                    .build()))
            .members(List.of(
                DebateRoomSession.Member.builder()
                    .userId(1L)
                    .userName("온보딩 전 사용자")
                    .role(DebateRoomSession.ROLE_PARTICIPANT)
                    .team("con")
                    .build()))
            .build();

        WaitingRoomStateRes state = WaitingRoomStateRes.of(session);

        assertThat(state.getParticipants())
            .extracting(WaitingRoomStateRes.Participant::getProfileImageId)
            .containsExactly((Integer) null);
        assertThat(state.getSlots())
            .extracting(WaitingRoomStateRes.Slot::getOccupantProfileImageId)
            .containsExactly((Integer) null);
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
