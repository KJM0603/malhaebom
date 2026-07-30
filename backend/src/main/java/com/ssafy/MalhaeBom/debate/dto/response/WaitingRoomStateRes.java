package com.ssafy.MalhaeBom.debate.dto.response;

import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import io.swagger.v3.oas.annotations.media.Schema;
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

    @Schema(description = "상태 (WAITING/IN_PROGRESS)")
    private String status;

    @Schema(description = "방장 유저 식별 번호")
    private Long hostUserId;

    @Schema(description = "총 인원")
    private int participantCount;

    @Schema(description = "방장 시작 가능 여부(모든 참여자 역할 선택 완료)")
    private boolean canStart;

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

        List<Participant> participants =
            session.getMembers().stream()
                .filter(m -> DebateRoomSession.ROLE_PARTICIPANT.equals(m.getRole()))
                .map(
                    m ->
                        Participant.builder()
                            .userId(m.getUserId())
                            .userName(m.getUserName())
                            .team(m.getTeam())
                            .ready(m.isReady())
                            .slotOrders(slotsByUser.getOrDefault(m.getUserId(), List.of()))
                            .build())
                .collect(Collectors.toList());

        List<Spectator> spectators =
            session.getMembers().stream()
                .filter(m -> DebateRoomSession.ROLE_SPECTATOR.equals(m.getRole()))
                .map(m -> new Spectator(m.getUserId(), m.getUserName()))
                .collect(Collectors.toList());

        List<Slot> slots =
            session.getRoleAssignments().stream()
                .map(
                    slot ->
                        Slot.builder()
                            .stepOrder(slot.getStepOrder())
                            .side(slot.getSide())
                            .roleLabel(slot.getRoleLabel())
                            .occupantUserId(slot.getUserId())
                            .occupantName(
                                slot.getUserId() == null ? null : nameByUser.get(slot.getUserId()))
                            .build())
                .collect(Collectors.toList());

        return WaitingRoomStateRes.builder()
            .debateRoomId(session.getDebateRoomId())
            .status(session.getStatus())
            .hostUserId(session.getHostUserId())
            .participantCount(session.getParticipantCount())
            .canStart(session.canStart())
            .participants(participants)
            .spectators(spectators)
            .slots(slots)
            .build();
    }

    @Getter
    @Builder
    @AllArgsConstructor
    public static class Participant {

        private Long userId;
        private String userName;
        private String team;
        private boolean ready;
        private List<Integer> slotOrders;
    }

    @Getter
    @AllArgsConstructor
    public static class Spectator {

        private Long userId;
        private String userName;
    }

    @Getter
    @Builder
    @AllArgsConstructor
    public static class Slot {

        private int stepOrder;
        private String side;
        private String roleLabel;
        private Long occupantUserId;
        private String occupantName;
    }
}
