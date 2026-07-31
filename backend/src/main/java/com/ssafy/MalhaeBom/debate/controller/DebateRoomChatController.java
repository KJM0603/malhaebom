package com.ssafy.MalhaeBom.debate.controller;

import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.debate.dto.request.ChatMessageReq;
import com.ssafy.MalhaeBom.debate.dto.response.ChatMessageRes;
import com.ssafy.MalhaeBom.moderation.service.BannedWordFilter;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import java.time.LocalDateTime;
import java.security.Principal;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Controller;

/**
 * 대기방 채팅. 클라이언트가 /app/debate-rooms/{id}/chat 로 보내면, 욕설 필터를 거쳐
 * /topic/debate-rooms/{id}/chat 구독자 전원에게 브로드캐스트한다. 존재하지 않는 sender 는 거부한다.
 */
@Controller
@RequiredArgsConstructor
public class DebateRoomChatController {

    private static final String CHAT_TOPIC = "/topic/debate-rooms/%d/chat";

    private final SimpMessagingTemplate messagingTemplate;
    private final BannedWordFilter bannedWordFilter;
    private final UserRepository userRepository;

    @MessageMapping("/debate-rooms/{debateRoomId}/chat")
    public void chat(
        @DestinationVariable Long debateRoomId, ChatMessageReq request, Principal principal) {

        User sender = userRepository.findById(authenticatedUserId(principal))
            .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
        if (sender.isWithdrawn()) {
            throw new BusinessException(ErrorCode.ACCOUNT_WITHDRAWN);
        }

        String content = bannedWordFilter.filter(request.getContent());

        ChatMessageRes message =
            ChatMessageRes.of(sender.getId(), sender.getRealName(), content, LocalDateTime.now());

        messagingTemplate.convertAndSend(String.format(CHAT_TOPIC, debateRoomId), message);
    }

    private Long authenticatedUserId(Principal principal) {
        try {
            if (principal == null) {
                throw new NumberFormatException();
            }
            return Long.valueOf(principal.getName());
        } catch (NumberFormatException exception) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
    }
}
