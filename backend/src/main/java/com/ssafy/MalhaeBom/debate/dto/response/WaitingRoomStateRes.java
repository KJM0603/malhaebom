package com.ssafy.MalhaeBom.debate.dto.response;

import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/**
 * 대기방 전체 상태 스냅샷. 액션(입장/역할선택/관전토글/준비/시작) 후 STOMP 로 방 전체에 broadcast 된다.
 */
@Getter
@Builder
@AllArgsConstructor
public class WaitingRoomStateRes {

    @Schema(description = "토론방 식별 번호")
    private Long debateRoomId;

    @Schema(description = "토론방 이름")
    private String roomName;

    @Schema(description = "토론 주제")
    private String debateTopic;

    @Schema(description = "상태 (WAITING/IN_PROGRESS)")
    private String status;

    @Schema(description = "Whether the current debate stage is paused")
    private boolean paused;

    @Schema(description = "토론방 상태 버전")
    private long stateVersion;

    @Schema(description = "방장 유저 식별 번호. JavaScript 정밀도 손실 방지를 위해 문자열로 전달")
    private String hostUserId;

    @Schema(description = "그룹 담당 교사 유저 식별 번호. JavaScript 정밀도 손실 방지를 위해 문자열로 전달")
    private String teacherUserId;

    @Schema(description = "총 인원")
    private int participantCount;

    @Schema(description = "방장 시작 가능 여부(모든 참여자 역할 선택 및 모든 발언 역할 배정 완료)")
    private boolean canStart;

    @Schema(description = "현재 발언 단계 순서")
    private Integer currentStageOrder;

    @Schema(description = "현재 발언 가능한 사용자 식별 번호 문자열 목록")
    private List<String> currentSpeakerIds;

    @Schema(description = "현재 단계의 그룹 전체 남은 발언 시간(초)")
    private Integer remainingStageTimeSeconds;

    @Schema(description = "현재 단계 경과 시간(초)")
    private Integer stageElapsedSeconds;

    @Schema(description = "현재 단계 종료 예정 시각")
    private Instant stageEndsAt;

    @Schema(description = "팀별 전체 발언 시간(초). 같은 stage는 그룹 전체 제한시간이므로 한 번만 합산")
    private Map<String, Integer> teamTotalTimeSeconds;

    @Schema(description = "서버가 계산한 팀별 남은 발언 시간(초). key는 slot의 side")
    private Map<String, Integer> remainingTeamTimeSeconds;

    @Schema(description = "참여자 목록")
    private List<Participant> participants;

    @Schema(description = "관전자 목록")
    private List<Spectator> spectators;

    @Schema(description = "발언 순서 목록(누가 어떤 역할)")
    private List<Slot> slots;

    public static WaitingRoomStateRes of(DebateRoomSession session) {

        Map<Long, List<Integer>> slotsByUser =
            session.getRoleAssignments().stream()
                .filter(slot -> slot.getUserId() != null)
                .collect(
                    Collectors.groupingBy(
                        DebateRoomSession.RoleAssignment::getUserId,
                        Collectors.mapping(
                            DebateRoomSession.RoleAssignment::getStepOrder, Collectors.toList())));

        Map<Long, String> nameByUser =
            session.getMembers().stream()
                .collect(
                    Collectors.toMap(
                        DebateRoomSession.Member::getUserId,
                        DebateRoomSession.Member::getUserName,
                        (a, b) -> a));

        // profileImageId 는 온보딩 전이거나 이 필드 도입 전에 저장된 세션이면 null 이라
        // toMap 을 쓰면 NPE 가 난다. null 을 허용하려면 직접 채워야 한다.
        Map<Long, Integer> profileImageByUser = new LinkedHashMap<>();
        session
            .getMembers()
            .forEach(m -> profileImageByUser.putIfAbsent(m.getUserId(), m.getProfileImageId()));

        List<Participant> participants =
            session.getMembers().stream()
                .filter(m -> DebateRoomSession.ROLE_PARTICIPANT.equals(m.getRole()))
                .map(
                    m ->
                        Participant.builder()
                            .userId(toUserId(m.getUserId()))
                            .userName(m.getUserName())
                            .profileImageId(m.getProfileImageId())
                            .team(m.getTeam())
                            .ready(m.isReady())
                            .audioEnabled(session.isAudioEnabled(m.getUserId()))
                            .videoEnabled(session.isVideoEnabled(m.getUserId()))
                            .slotOrders(slotsByUser.getOrDefault(m.getUserId(), List.of()))
                            .build())
                .collect(Collectors.toList());

        List<Spectator> spectators =
            session.getMembers().stream()
                .filter(m -> DebateRoomSession.ROLE_SPECTATOR.equals(m.getRole()))
                .map(
                    m ->
                        new Spectator(
                            toUserId(m.getUserId()), m.getUserName(), m.getProfileImageId()))
                .collect(Collectors.toList());

        List<Slot> slots =
            session.getRoleAssignments().stream()
                .map(
                    slot ->
                        Slot.builder()
                            .stepOrder(slot.getStepOrder())
                            .side(slot.getSide())
                            .roleLabel(slot.getRoleLabel())
                            .speechSeconds(session.speechSecondsFor(slot))
                            .occupantUserId(toUserId(slot.getUserId()))
                            .occupantName(
                                slot.getUserId() == null ? null : nameByUser.get(slot.getUserId()))
                            .occupantProfileImageId(
                                slot.getUserId() == null
                                    ? null
                                    : profileImageByUser.get(slot.getUserId()))
                            .build())
                .collect(Collectors.toList());

        return WaitingRoomStateRes.builder()
            .debateRoomId(session.getDebateRoomId())
            .roomName(session.getRoomName())
            .debateTopic(session.getDebateTopic())
            .status(session.getStatus())
            .paused(session.isPaused())
            .stateVersion(session.getStateVersion())
            .hostUserId(toUserId(session.getHostUserId()))
            .teacherUserId(toUserId(session.getTeacherUserId()))
            .participantCount(session.getParticipantCount())
            .canStart(session.canStart())
            .currentStageOrder(session.getCurrentStageOrder())
            .currentSpeakerIds(
                session.getCurrentSpeakerIds().stream()
                    .map(WaitingRoomStateRes::toUserId)
                    .toList())
            .remainingStageTimeSeconds(session.getRemainingStageTimeSeconds())
            .stageElapsedSeconds(session.getStageElapsedSeconds())
            .stageEndsAt(toInstant(session.getStageEndsAtEpochMillis()))
            .teamTotalTimeSeconds(session.teamTotalTimeSeconds())
            .remainingTeamTimeSeconds(session.remainingTeamTimeSeconds(Instant.now().toEpochMilli()))
            .participants(participants)
            .spectators(spectators)
            .slots(slots)
            .build();
    }

    private static Instant toInstant(Long epochMillis) {
        return epochMillis == null ? null : Instant.ofEpochMilli(epochMillis);
    }

    private static String toUserId(Long userId) {
        return userId == null ? null : userId.toString();
    }

    @Getter
    @Builder
    @AllArgsConstructor
    public static class Participant {

        @Schema(description = "유저 식별 번호 문자열")
        private String userId;
        private String userName;

        @Schema(description = "프로필 이미지 번호(1~8). 온보딩 전이면 null")
        private Integer profileImageId;

        private String team;
        private boolean ready;
        private boolean audioEnabled;
        private boolean videoEnabled;
        private List<Integer> slotOrders;
    }

    @Getter
    @AllArgsConstructor
    public static class Spectator {

        @Schema(description = "유저 식별 번호 문자열")
        private String userId;
        private String userName;

        @Schema(description = "프로필 이미지 번호(1~8). 온보딩 전이면 null")
        private Integer profileImageId;
    }

    @Getter
    @Builder
    @AllArgsConstructor
    public static class Slot {

        private int stepOrder;
        private String side;
        private String roleLabel;
        @Schema(description = "해당 슬롯의 발언 제한 시간(초)")
        private int speechSeconds;
        @Schema(description = "배정된 유저 식별 번호 문자열")
        private String occupantUserId;
        private String occupantName;

        @Schema(description = "배정된 유저의 프로필 이미지 번호(1~8). 빈 자리거나 온보딩 전이면 null")
        private Integer occupantProfileImageId;
    }
}
