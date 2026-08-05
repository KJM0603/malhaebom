package com.ssafy.MalhaeBom.debate.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DebateRoomSessionTests {

    @Test
    void advancesStateVersionForEachPublishedStateChange() {
        DebateRoomSession session =
            DebateRoomSession.builder()
                .debateRoomId(10L)
                .participantCount(2)
                .status(DebateRoomSession.STATUS_WAITING)
                .build();

        assertThat(session.getStateVersion()).isZero();
        assertThat(session.advanceStateVersion()).isEqualTo(1L);
        assertThat(session.advanceStateVersion()).isEqualTo(2L);
        assertThat(session.getStateVersion()).isEqualTo(2L);
    }

    @Test
    void allowsHostToStartWhileSpectatingWhenParticipantsAreAssignedRoles() {
        DebateRoomSession session =
            DebateRoomSession.builder()
                .debateRoomId(10L)
                .hostUserId(1L)
                .participantCount(1)
                .status(DebateRoomSession.STATUS_WAITING)
                .roleAssignments(List.of(
                    DebateRoomSession.RoleAssignment.builder()
                        .stepOrder(1)
                        .side(DebateRoomSession.SIDE_PRO)
                        .userId(2L)
                        .build()))
                .members(List.of(
                    DebateRoomSession.Member.builder()
                        .userId(1L)
                        .role(DebateRoomSession.ROLE_SPECTATOR)
                        .build(),
                    DebateRoomSession.Member.builder()
                        .userId(2L)
                        .role(DebateRoomSession.ROLE_PARTICIPANT)
                        .build()))
                .build();

        assertThat(session.canStart()).isTrue();

        session.validateStart(1L);
        session.start(1L);

        assertThat(session.getStatus()).isEqualTo(DebateRoomSession.STATUS_IN_PROGRESS);
    }

    @Test
    void doesNotAllowStartWhenAnySpeakingSlotIsUnassigned() {
        DebateRoomSession session =
            DebateRoomSession.builder()
                .debateRoomId(10L)
                .hostUserId(1L)
                .participantCount(1)
                .status(DebateRoomSession.STATUS_WAITING)
                .roleAssignments(List.of(
                    DebateRoomSession.RoleAssignment.builder()
                        .stepOrder(1)
                        .side(DebateRoomSession.SIDE_PRO)
                        .userId(2L)
                        .build(),
                    DebateRoomSession.RoleAssignment.builder()
                        .stepOrder(1)
                        .side(DebateRoomSession.SIDE_CON)
                        .userId(null)
                        .build()))
                .members(List.of(
                    DebateRoomSession.Member.builder()
                        .userId(1L)
                        .role(DebateRoomSession.ROLE_SPECTATOR)
                        .build(),
                    DebateRoomSession.Member.builder()
                        .userId(2L)
                        .role(DebateRoomSession.ROLE_PARTICIPANT)
                        .build()))
                .build();

        assertThat(session.canStart()).isFalse();
        assertThatThrownBy(() -> session.validateStart(1L))
            .isInstanceOfSatisfying(
                BusinessException.class,
                exception ->
                    assertThat(exception.errorCode()).isEqualTo(ErrorCode.DEBATE_START_NOT_READY));
    }

    @Test
    void doesNotAllowStartWhenNoParticipantOwnsASpeakingSlot() {
        DebateRoomSession session =
            DebateRoomSession.builder()
                .debateRoomId(10L)
                .hostUserId(1L)
                .participantCount(1)
                .status(DebateRoomSession.STATUS_WAITING)
                .members(List.of(
                    DebateRoomSession.Member.builder()
                        .userId(1L)
                        .role(DebateRoomSession.ROLE_SPECTATOR)
                        .build(),
                    DebateRoomSession.Member.builder()
                        .userId(2L)
                        .role(DebateRoomSession.ROLE_PARTICIPANT)
                        .build()))
                .build();

        assertThat(session.canStart()).isFalse();
        assertThatThrownBy(() -> session.validateStart(1L))
            .isInstanceOfSatisfying(
                BusinessException.class,
                exception ->
                    assertThat(exception.errorCode()).isEqualTo(ErrorCode.DEBATE_START_NOT_READY));
    }

    @Test
    void doesNotAllowStartWhenHostHasLeftTheSession() {
        DebateRoomSession session =
            DebateRoomSession.builder()
                .debateRoomId(10L)
                .hostUserId(1L)
                .participantCount(1)
                .status(DebateRoomSession.STATUS_WAITING)
                .roleAssignments(List.of(
                    DebateRoomSession.RoleAssignment.builder()
                        .stepOrder(1)
                        .side(DebateRoomSession.SIDE_PRO)
                        .userId(2L)
                        .build()))
                .members(List.of(
                    DebateRoomSession.Member.builder()
                        .userId(2L)
                        .role(DebateRoomSession.ROLE_PARTICIPANT)
                        .build()))
                .build();

        assertThat(session.canStart()).isFalse();
        assertThatThrownBy(() -> session.validateStart(1L))
            .isInstanceOfSatisfying(
                BusinessException.class,
                exception ->
                    assertThat(exception.errorCode()).isEqualTo(ErrorCode.DEBATE_START_NOT_READY));
    }

    @Test
    void assignsDifferentUsersToDifferentSlotsInTheSameStage() {
        DebateRoomSession session =
            DebateRoomSession.builder()
                .debateRoomId(10L)
                .participantCount(2)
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

        session.enter(1L, "첫 번째 사용자", 1);
        session.enter(2L, "두 번째 사용자", 1);
        session.selectSlot(1L, 1);
        session.selectSlot(2L, 1);

        assertThat(session.getRoleAssignments())
            .extracting(DebateRoomSession.RoleAssignment::getUserId)
            .containsExactly(1L, 2L);
    }

    @Test
    void enforcesParticipantCapacityAndFreezesMembershipAfterStart() {
        DebateRoomSession session =
            DebateRoomSession.builder()
                .debateRoomId(10L)
                .participantCount(1)
                .status(DebateRoomSession.STATUS_WAITING)
                .build();

        session.enter(1L, "첫 번째 사용자", 1);

        assertThatThrownBy(() -> session.enter(2L, "두 번째 사용자", 1))
            .isInstanceOfSatisfying(
                BusinessException.class,
                exception -> assertThat(exception.errorCode()).isEqualTo(ErrorCode.DEBATE_ROOM_FULL));

        session.beginPreparing(1, List.of(1L), 5, 0L);

        assertThatThrownBy(() -> session.toggleSpectator(1L))
            .isInstanceOfSatisfying(
                BusinessException.class,
                exception ->
                    assertThat(exception.errorCode()).isEqualTo(ErrorCode.DEBATE_ALREADY_STARTED));
    }

    @Test
    void allowsANewSpectatorDuringDebateButDoesNotConvertAnExistingParticipant() {
        DebateRoomSession session =
            DebateRoomSession.builder()
                .debateRoomId(10L)
                .participantCount(1)
                .status(DebateRoomSession.STATUS_WAITING)
                .build();
        session.enter(1L, "참가자", 1);
        session.beginPreparing(1, List.of(1L), 5, 0L);

        session.becomeSpectator(2L, "관전자", 1);

        assertThat(session.getMembers())
            .extracting(
                DebateRoomSession.Member::getUserId,
                DebateRoomSession.Member::getRole)
            .containsExactly(
                org.assertj.core.groups.Tuple.tuple(1L, DebateRoomSession.ROLE_PARTICIPANT),
                org.assertj.core.groups.Tuple.tuple(2L, DebateRoomSession.ROLE_SPECTATOR));
        assertThatThrownBy(() -> session.becomeSpectator(1L, "참가자", 1))
            .isInstanceOfSatisfying(
                BusinessException.class,
                exception ->
                    assertThat(exception.errorCode()).isEqualTo(ErrorCode.DEBATE_ALREADY_STARTED));
    }

    /** 대기방 세션은 users.profile_image_id 사본을 들고 있어야 다른 참가자의 아바타를 브로드캐스트할 수 있다. */
    @Test
    void keepsProfileImageIdOfParticipantsAndSpectators() {
        DebateRoomSession session =
            DebateRoomSession.builder()
                .debateRoomId(10L)
                .participantCount(2)
                .status(DebateRoomSession.STATUS_WAITING)
                .build();

        session.enter(1L, "참가자", 5);
        session.becomeSpectator(2L, "관전자", 8);

        assertThat(session.getMembers())
            .extracting(
                DebateRoomSession.Member::getUserId,
                DebateRoomSession.Member::getProfileImageId)
            .containsExactly(
                org.assertj.core.groups.Tuple.tuple(1L, 5),
                org.assertj.core.groups.Tuple.tuple(2L, 8));
    }

    /** 참여자 <-> 관전자 전환은 역할만 바꾸고 프로필 이미지는 유지해야 한다. */
    @Test
    void keepsProfileImageIdWhenTogglingSpectator() {
        DebateRoomSession session =
            DebateRoomSession.builder()
                .debateRoomId(10L)
                .participantCount(1)
                .status(DebateRoomSession.STATUS_WAITING)
                .build();
        session.enter(1L, "참가자", 4);

        session.toggleSpectator(1L);

        assertThat(session.getMembers())
            .extracting(
                DebateRoomSession.Member::getRole,
                DebateRoomSession.Member::getProfileImageId)
            .containsExactly(
                org.assertj.core.groups.Tuple.tuple(DebateRoomSession.ROLE_SPECTATOR, 4));
    }

    @Test
    void removesWaitingMemberAndReleasesSelectedSlotsWhenLeaving() {
        DebateRoomSession session =
            DebateRoomSession.builder()
                .debateRoomId(10L)
                .participantCount(2)
                .status(DebateRoomSession.STATUS_WAITING)
                .roleAssignments(
                    new java.util.ArrayList<>(List.of(
                        DebateRoomSession.RoleAssignment.builder()
                            .stepOrder(1)
                            .side(DebateRoomSession.SIDE_PRO)
                            .userId(1L)
                            .build())))
                .build();

        session.enter(1L, "participant", 1);

        assertThat(session.leave(1L)).isTrue();
        assertThat(session.getMembers()).isEmpty();
        assertThat(session.getRoleAssignments().get(0).getUserId()).isNull();
    }

    @Test
    void allowsSpectatorToLeaveDuringDebateButKeepsParticipant() {
        DebateRoomSession session =
            DebateRoomSession.builder()
                .debateRoomId(10L)
                .participantCount(1)
                .status(DebateRoomSession.STATUS_WAITING)
                .build();
        session.enter(1L, "participant", 1);
        session.beginPreparing(1, List.of(1L), 5, 0L);
        session.becomeSpectator(2L, "spectator", 1);

        assertThat(session.leave(2L)).isTrue();
        assertThat(session.getMembers())
            .extracting(DebateRoomSession.Member::getUserId)
            .containsExactly(1L);
        assertThatThrownBy(() -> session.leave(1L))
            .isInstanceOfSatisfying(
                BusinessException.class,
                 exception ->
                     assertThat(exception.errorCode()).isEqualTo(ErrorCode.DEBATE_ALREADY_STARTED));
    }

    @Test
    void keepsTeacherParticipantMicrophoneAvailableOnTheirSpeakingTurn() {
        DebateRoomSession session =
            DebateRoomSession.builder()
                .debateRoomId(10L)
                .teacherUserId(1L)
                .status(DebateRoomSession.STATUS_WAITING)
                .currentSpeakerIds(List.of(1L))
                .members(List.of(
                    DebateRoomSession.Member.builder()
                        .userId(1L)
                        .role(DebateRoomSession.ROLE_PARTICIPANT)
                        .build()))
                .build();

        session.beginSpeech(60, 0L);

        assertThat(session.isAudioEnabled(1L)).isTrue();
        assertThat(session.isVideoEnabled(1L)).isTrue();

        session.setMediaOverride(1L, true, false);
        session.pause(1_000L);
        assertThat(session.isAudioEnabled(1L)).isFalse();
        session.resume(5_000L);
        session.clearAudioOverrides();

        assertThat(session.isAudioEnabled(1L)).isTrue();
    }

    @Test
    void onlyShowsTeacherSpectatorMediaWhilePaused() {
        DebateRoomSession session =
            DebateRoomSession.builder()
                .debateRoomId(10L)
                .teacherUserId(1L)
                .status(DebateRoomSession.STATUS_WAITING)
                .members(List.of(
                    DebateRoomSession.Member.builder()
                        .userId(1L)
                        .role(DebateRoomSession.ROLE_SPECTATOR)
                        .build()))
                .build();
        session.beginSpeech(60, 0L);

        assertThat(session.isAudioEnabled(1L)).isFalse();
        assertThat(session.isVideoEnabled(1L)).isFalse();

        session.pause(1_000L);
        assertThat(session.isAudioEnabled(1L)).isTrue();
        assertThat(session.isVideoEnabled(1L)).isTrue();

        session.resume(5_000L);
        assertThat(session.isAudioEnabled(1L)).isFalse();
        assertThat(session.isVideoEnabled(1L)).isFalse();
    }

    @Test
    void rejectsTeacherParticipantLeavingWhileTheyAreTheCurrentSpeaker() {
        DebateRoomSession session =
            DebateRoomSession.builder()
                .debateRoomId(10L)
                .teacherUserId(1L)
                .participantCount(1)
                .status(DebateRoomSession.STATUS_WAITING)
                .members(List.of(
                    DebateRoomSession.Member.builder()
                        .userId(1L)
                        .role(DebateRoomSession.ROLE_PARTICIPANT)
                        .build()))
            .build();
        session.beginPreparing(1, List.of(1L), 5, 0L);

        assertThatThrownBy(() -> session.leave(1L))
            .isInstanceOfSatisfying(
                BusinessException.class,
                exception ->
                    assertThat(exception.errorCode())
                        .isEqualTo(ErrorCode.DEBATE_CURRENT_SPEAKER_CANNOT_LEAVE));
        assertThat(session.getMembers())
            .extracting(DebateRoomSession.Member::getUserId)
            .containsExactly(1L);
    }

    @Test
    void allowsTeacherParticipantToLeaveWhenTheyAreNotTheCurrentSpeaker() {
        DebateRoomSession session =
            DebateRoomSession.builder()
                .debateRoomId(10L)
                .teacherUserId(1L)
                .participantCount(2)
                .status(DebateRoomSession.STATUS_WAITING)
                .roleAssignments(
                    new java.util.ArrayList<>(List.of(
                        DebateRoomSession.RoleAssignment.builder()
                            .stepOrder(2)
                            .side(DebateRoomSession.SIDE_PRO)
                            .userId(1L)
                            .build())))
                .members(List.of(
                    DebateRoomSession.Member.builder()
                        .userId(1L)
                        .role(DebateRoomSession.ROLE_PARTICIPANT)
                        .build()))
                .build();
        session.beginPreparing(1, List.of(2L), 5, 0L);

        assertThat(session.leave(1L)).isTrue();
        assertThat(session.getMembers()).isEmpty();
        assertThat(session.getRoleAssignments().get(0).getUserId()).isNull();
    }

    @Test
    void assignsTheRequestedSideWhenAStageHasTwoSlots() {
        DebateRoomSession session =
            DebateRoomSession.builder()
                .debateRoomId(10L)
                .participantCount(1)
                .status(DebateRoomSession.STATUS_WAITING)
                .roleAssignments(List.of(
                    DebateRoomSession.RoleAssignment.builder()
                        .stepOrder(1)
                        .side(DebateRoomSession.SIDE_PRO)
                        .roleLabel("찬성 교차 질문")
                        .build(),
                    DebateRoomSession.RoleAssignment.builder()
                        .stepOrder(1)
                        .side(DebateRoomSession.SIDE_CON)
                        .roleLabel("반대 교차 질문")
                        .build()))
                .build();

        session.enter(1L, "반대 사용자", 1);
        session.selectSlot(1L, 1, DebateRoomSession.SIDE_CON);

        assertThat(session.getRoleAssignments())
            .extracting(
                DebateRoomSession.RoleAssignment::getSide,
                DebateRoomSession.RoleAssignment::getUserId)
            .containsExactly(
                org.assertj.core.groups.Tuple.tuple(DebateRoomSession.SIDE_PRO, null),
                org.assertj.core.groups.Tuple.tuple(DebateRoomSession.SIDE_CON, 1L));
    }

    @Test
    void releasesOnlyTheSelectedSlotAndKeepsTheTeamWhileOtherSlotsRemain() {
        DebateRoomSession session =
            DebateRoomSession.builder()
                .debateRoomId(10L)
                .participantCount(1)
                .status(DebateRoomSession.STATUS_WAITING)
                .roleAssignments(List.of(
                    DebateRoomSession.RoleAssignment.builder()
                        .stepOrder(1)
                        .side(DebateRoomSession.SIDE_PRO)
                        .roleLabel("찬성 입론")
                        .build(),
                    DebateRoomSession.RoleAssignment.builder()
                        .stepOrder(3)
                        .side(DebateRoomSession.SIDE_PRO)
                        .roleLabel("찬성 1차 논박")
                        .build()))
                .build();
        session.enter(1L, "찬성 사용자", 1);
        session.selectSlot(1L, 1, DebateRoomSession.SIDE_PRO);
        session.selectSlot(1L, 3, DebateRoomSession.SIDE_PRO);
        session.setReady(1L, true);

        session.releaseSlot(1L, 3, DebateRoomSession.SIDE_PRO);

        assertThat(session.getRoleAssignments())
            .extracting(
                DebateRoomSession.RoleAssignment::getStepOrder,
                DebateRoomSession.RoleAssignment::getUserId)
            .containsExactly(
                org.assertj.core.groups.Tuple.tuple(1, 1L),
                org.assertj.core.groups.Tuple.tuple(3, null));
        assertThat(session.getMembers().get(0).getTeam()).isEqualTo(DebateRoomSession.SIDE_PRO);
        assertThat(session.getMembers().get(0).isReady()).isFalse();
    }

    @Test
    void clearsTheTeamWhenTheLastSelectedSlotIsReleased() {
        DebateRoomSession session =
            DebateRoomSession.builder()
                .debateRoomId(10L)
                .participantCount(1)
                .status(DebateRoomSession.STATUS_WAITING)
                .roleAssignments(List.of(
                    DebateRoomSession.RoleAssignment.builder()
                        .stepOrder(1)
                        .side(DebateRoomSession.SIDE_PRO)
                        .roleLabel("찬성 입론")
                        .build()))
                .build();
        session.enter(1L, "찬성 사용자", 1);
        session.selectSlot(1L, 1, DebateRoomSession.SIDE_PRO);

        session.releaseSlot(1L, 1, null);

        assertThat(session.getRoleAssignments().get(0).getUserId()).isNull();
        assertThat(session.getMembers().get(0).getTeam()).isNull();
        assertThat(session.ownsSlot(1L)).isFalse();
    }

    @Test
    void doesNotReleaseASlotThatTheRequesterDoesNotOwn() {
        DebateRoomSession session =
            DebateRoomSession.builder()
                .debateRoomId(10L)
                .participantCount(2)
                .status(DebateRoomSession.STATUS_WAITING)
                .roleAssignments(List.of(
                    DebateRoomSession.RoleAssignment.builder()
                        .stepOrder(1)
                        .side(DebateRoomSession.SIDE_PRO)
                        .roleLabel("찬성 입론")
                        .build()))
                .build();
        session.enter(1L, "찬성 사용자", 1);
        session.enter(2L, "다른 사용자", 1);
        session.selectSlot(1L, 1, DebateRoomSession.SIDE_PRO);

        assertThatThrownBy(() -> session.releaseSlot(2L, 1, DebateRoomSession.SIDE_PRO))
            .isInstanceOfSatisfying(
                BusinessException.class,
                exception ->
                    assertThat(exception.errorCode()).isEqualTo(ErrorCode.DEBATE_SLOT_NOT_FOUND));
        assertThat(session.getRoleAssignments().get(0).getUserId()).isEqualTo(1L);
    }

    @Test
    void doesNotReleaseASlotAfterTheDebateHasStarted() {
        DebateRoomSession session =
            DebateRoomSession.builder()
                .debateRoomId(10L)
                .participantCount(1)
                .status(DebateRoomSession.STATUS_WAITING)
                .roleAssignments(List.of(
                    DebateRoomSession.RoleAssignment.builder()
                        .stepOrder(1)
                        .side(DebateRoomSession.SIDE_PRO)
                        .roleLabel("찬성 입론")
                        .build()))
                .build();
        session.enter(1L, "찬성 사용자", 1);
        session.selectSlot(1L, 1, DebateRoomSession.SIDE_PRO);
        session.beginPreparing(1, List.of(1L), 5, 0L);

        assertThatThrownBy(() -> session.releaseSlot(1L, 1, DebateRoomSession.SIDE_PRO))
            .isInstanceOfSatisfying(
                BusinessException.class,
                exception ->
                    assertThat(exception.errorCode()).isEqualTo(ErrorCode.DEBATE_ALREADY_STARTED));
    }

    @Test
    void calculatesSlotAndTeamSpeechTimesWithoutDoubleCountingSharedStages() {
        DebateRoomSession session = timedSession();

        assertThat(session.speechSecondsFor(session.getRoleAssignments().get(0))).isEqualTo(2);
        assertThat(session.teamTotalTimeSeconds())
            .containsExactlyInAnyOrderEntriesOf(Map.of("pro", 5, "con", 2));

        session.beginPreparing(1, List.of(10L, 20L), 5, 0L);
        assertThat(session.remainingTeamTimeSeconds(4_999L))
            .containsExactlyInAnyOrderEntriesOf(Map.of("pro", 5, "con", 2));

        session.beginSpeech(2, 5_000L);
        assertThat(session.remainingTeamTimeSeconds(6_000L))
            .containsExactlyInAnyOrderEntriesOf(Map.of("pro", 4, "con", 1));

        session.beginPreparing(2, List.of(10L), 1, 7_000L);
        assertThat(session.remainingTeamTimeSeconds(7_000L))
            .containsExactlyInAnyOrderEntriesOf(Map.of("pro", 3, "con", 0));

        session.beginSpeech(3, 8_000L);
        assertThat(session.remainingTeamTimeSeconds(9_000L))
            .containsExactlyInAnyOrderEntriesOf(Map.of("pro", 2, "con", 0));

        session.finish();
        assertThat(session.remainingTeamTimeSeconds(10_000L))
            .containsExactlyInAnyOrderEntriesOf(Map.of("pro", 0, "con", 0));
    }

    @Test
    void pausesAndResumesTheCurrentStageWithoutConsumingPausedTime() {
        DebateRoomSession session = timedSession();
        session.beginPreparing(1, List.of(10L, 20L), 5, 0L);
        session.beginSpeech(2, 5_000L);

        session.pause(6_000L);

        assertThat(session.isPaused()).isTrue();
        assertThat(session.getPausedAtEpochMillis()).isEqualTo(6_000L);
        assertThat(session.getRemainingStageTimeSeconds()).isEqualTo(1);
        assertThat(session.getStageElapsedSeconds()).isEqualTo(1);
        assertThat(session.getStageEndsAtEpochMillis()).isNull();
        assertThat(session.remainingTeamTimeSeconds(60_000L))
            .containsExactlyInAnyOrderEntriesOf(Map.of("pro", 4, "con", 1));

        session.resume(60_000L);

        assertThat(session.isPaused()).isFalse();
        assertThat(session.getPausedAtEpochMillis()).isNull();
        assertThat(session.getStageEndsAtEpochMillis()).isEqualTo(61_000L);
        assertThat(session.remainingTeamTimeSeconds(60_500L))
            .containsExactlyInAnyOrderEntriesOf(Map.of("pro", 4, "con", 1));
    }

    private DebateRoomSession timedSession() {
        return DebateRoomSession.builder()
            .debateRoomId(10L)
            .status(DebateRoomSession.STATUS_WAITING)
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
