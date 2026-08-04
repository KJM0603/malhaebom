package com.ssafy.MalhaeBom.debate.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/** 토론방 상태 변경을 WebSocket으로 전달하는 공통 이벤트 envelope. */
@Getter
@Builder
@AllArgsConstructor
public class DebateRoomStateEvent {

    @Schema(description = "이벤트 고유 식별자")
    private String eventId;

    @Schema(description = "상태 변경 이벤트 유형")
    private DebateRoomStateEventType type;

    @Schema(description = "토론방 식별 번호")
    private Long debateRoomId;

    @Schema(description = "토론방 상태 버전")
    private long stateVersion;

    @Schema(description = "이벤트 발생 시각")
    private Instant occurredAt;

    @Schema(description = "서버 기준 현재 시각")
    private Instant serverNow;

    @Schema(description = "이벤트 발생 후의 전체 토론방 상태")
    private WaitingRoomStateRes state;

    private String message;

    public static DebateRoomStateEvent of(
        DebateRoomStateEventType type, WaitingRoomStateRes state) {

        return of(type, state, null);
    }

    public static DebateRoomStateEvent of(
        DebateRoomStateEventType type, WaitingRoomStateRes state, String message) {

        Instant now = Instant.now();

        return DebateRoomStateEvent.builder()
            .eventId(UUID.randomUUID().toString())
            .type(type)
            .debateRoomId(state.getDebateRoomId())
            .stateVersion(state.getStateVersion())
            .occurredAt(now)
            .serverNow(now)
            .state(state)
            .message(message)
            .build();
    }
}
