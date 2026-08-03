package com.ssafy.MalhaeBom.debate.controller;

import com.ssafy.MalhaeBom.debate.controller.api.WaitingRoomApiSpec;
import com.ssafy.MalhaeBom.debate.dto.request.ReadyReq;
import com.ssafy.MalhaeBom.debate.dto.request.SelectRoleReq;
import com.ssafy.MalhaeBom.debate.dto.response.WaitingRoomStateRes;
import com.ssafy.MalhaeBom.debate.service.WaitingRoomService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.web.bind.annotation.RestController;

/**
 * 대기방 액션 REST. 각 액션은 Redis 세션을 변경한 뒤, 바뀐 상태를 /topic/debate-rooms/{id} 로 STOMP broadcast 한다.
 * 클라이언트는 그 토픽을 구독해 실시간으로 대기방 상태를 갱신한다. 행위자는 CurrentUserIdProvider 로 식별된다(로컬:
 * 더미 헤더, 운영: JWT).
 */
@RestController
@RequiredArgsConstructor
public class WaitingRoomController implements WaitingRoomApiSpec {

    private static final String STATE_TOPIC = "/topic/debate-rooms/%d";

    private final WaitingRoomService waitingRoomService;
    private final SimpMessagingTemplate messagingTemplate;

    @Override
    public ResponseEntity<WaitingRoomStateRes> getState(Long debateRoomId) {
        return ResponseEntity.ok(waitingRoomService.getState(debateRoomId));
    }

    @Override
    public ResponseEntity<WaitingRoomStateRes> enter(Long debateRoomId) {
        return ResponseEntity.ok(broadcast(debateRoomId, waitingRoomService.enter(debateRoomId)));
    }

    @Override
    public ResponseEntity<WaitingRoomStateRes> leave(Long debateRoomId) {
        return ResponseEntity.ok(broadcast(debateRoomId, waitingRoomService.leave(debateRoomId)));
    }

    @Override
    public ResponseEntity<WaitingRoomStateRes> becomeSpectator(Long debateRoomId) {
        return ResponseEntity.ok(
            broadcast(debateRoomId, waitingRoomService.becomeSpectator(debateRoomId)));
    }

    @Override
    public ResponseEntity<WaitingRoomStateRes> toggleSpectator(Long debateRoomId) {
        return ResponseEntity.ok(
            broadcast(debateRoomId, waitingRoomService.toggleSpectator(debateRoomId)));
    }

    @Override
    public ResponseEntity<WaitingRoomStateRes> selectRole(
        Long debateRoomId, SelectRoleReq request) {
        return ResponseEntity.ok(
            broadcast(debateRoomId, waitingRoomService.selectRole(debateRoomId, request.getStepOrder())));
    }

    @Override
    public ResponseEntity<WaitingRoomStateRes> resetSelection(Long debateRoomId) {
        return ResponseEntity.ok(
            broadcast(debateRoomId, waitingRoomService.resetSelection(debateRoomId)));
    }

    @Override
    public ResponseEntity<WaitingRoomStateRes> ready(Long debateRoomId, ReadyReq request) {
        return ResponseEntity.ok(
            broadcast(debateRoomId, waitingRoomService.ready(debateRoomId, request.getReady())));
    }

    @Override
    public ResponseEntity<WaitingRoomStateRes> start(Long debateRoomId) {
        return ResponseEntity.ok(broadcast(debateRoomId, waitingRoomService.start(debateRoomId)));
    }

    private WaitingRoomStateRes broadcast(Long debateRoomId, WaitingRoomStateRes state) {
        messagingTemplate.convertAndSend(String.format(STATE_TOPIC, debateRoomId), state);
        return state;
    }
}
