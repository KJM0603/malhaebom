package com.ssafy.MalhaeBom.debate.dto.response;

import com.ssafy.MalhaeBom.debate.domain.DebateRoom;
import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
@AllArgsConstructor
public class DebateRoomDetailRes {

    @Schema(description = "토론방 식별 번호")
    private Long debateRoomId;

    @Schema(description = "방 제목")
    private String roomName;

    @Schema(description = "토론 주제(논제)")
    private String debateTopic;

    @Schema(description = "토론 종류")
    private String debateType;

    @Schema(description = "방장 유저 식별 번호")
    private Long hostUserId;

    @Schema(description = "방장(토론방 생성자) 이름")
    private String hostUserName;

    @Schema(description = "그룹 식별 번호")
    private Long groupId;

    @Schema(description = "생성 시각")
    private LocalDateTime createdAt;

    @Schema(description = "종료 시각")
    private LocalDateTime endedAt;

    @Schema(description = "현재 참여자 수")
    private int participantCount;

    @Schema(description = "현재 관전자 수")
    private int spectatorCount;

    @Schema(
        description = "토론 진행 상태",
        allowableValues = {"WAITING", "PREPARING", "IN_PROGRESS", "FINISHED"})
    private String status;

    @Schema(description = "토론 진행중 여부(PREPARING/IN_PROGRESS)")
    private boolean inProgress;

    public static DebateRoomDetailRes from(
        final DebateRoom debateRoom,
        String hostUserName,
        String status,
        int participantCount,
        int spectatorCount) {

        return DebateRoomDetailRes.builder()
            .debateRoomId(debateRoom.getId())
            .roomName(debateRoom.getRoomName())
            .debateTopic(debateRoom.getDebateTopic())
            .debateType(debateRoom.getDebateType())
            .hostUserId(debateRoom.getHostUserId())
            .hostUserName(hostUserName)
            .groupId(debateRoom.getGroupId())
            .createdAt(debateRoom.getCreatedAt())
            .endedAt(debateRoom.getEndedAt())
            .participantCount(participantCount)
            .spectatorCount(spectatorCount)
            .status(status)
            .inProgress(
                DebateRoomSession.STATUS_PREPARING.equals(status)
                    || DebateRoomSession.STATUS_IN_PROGRESS.equals(status))
            .build();
    }
}
