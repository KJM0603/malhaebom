package com.ssafy.MalhaeBom.debate.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DebateRoomCommonRes {

    @Schema(description = "토론방 식별 번호")
    private Long debateRoomId;

    public static DebateRoomCommonRes from(final Long debateRoomId) {

        return DebateRoomCommonRes.builder()
            .debateRoomId(debateRoomId)
            .build();
    }
}
