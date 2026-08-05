package com.ssafy.MalhaeBom.debate.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 대기방 채팅 전송 메시지 (STOMP payload)
 */
@Getter
@NoArgsConstructor
public class ChatMessageReq {

    @Schema(description = "보낸 사람 유저 식별 번호")
    private Long senderId;

    @Schema(description = "메시지 내용")
    private String content;
}
