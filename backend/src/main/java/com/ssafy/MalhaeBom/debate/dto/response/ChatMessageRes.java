package com.ssafy.MalhaeBom.debate.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
@AllArgsConstructor
public class ChatMessageRes {

    @Schema(description = "보낸 사람 유저 식별 번호")
    private Long senderId;

    @Schema(description = "보낸 사람 이름")
    private String senderName;

    @Schema(description = "메시지 내용(욕설 필터 적용)")
    private String content;

    @Schema(description = "전송 시각")
    private LocalDateTime sentAt;

    public static ChatMessageRes of(
        Long senderId, String senderName, String content, LocalDateTime sentAt) {

        return ChatMessageRes.builder()
            .senderId(senderId)
            .senderName(senderName)
            .content(content)
            .sentAt(sentAt)
            .build();
    }
}
