package com.ssafy.MalhaeBom.debate.controller;

import com.ssafy.MalhaeBom.debate.controller.api.WaitingRoomApiSpec;
import com.ssafy.MalhaeBom.debate.dto.request.ReadyReq;
import com.ssafy.MalhaeBom.debate.dto.request.SelectRoleReq;
import com.ssafy.MalhaeBom.debate.dto.request.MediaControlReq;
import com.ssafy.MalhaeBom.debate.dto.response.DebateRoomStateEventType;
import com.ssafy.MalhaeBom.debate.dto.response.WaitingRoomStateRes;
import com.ssafy.MalhaeBom.debate.service.DebateRoomStatePublisher;
import com.ssafy.MalhaeBom.debate.service.DebateControlService;
import com.ssafy.MalhaeBom.debate.service.DebateStartService;
import com.ssafy.MalhaeBom.debate.service.DebateStageTransitionService;
import com.ssafy.MalhaeBom.debate.service.WaitingRoomService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

/**
 * 대기방 액션 REST. 각 액션은 Redis 세션을 변경한 뒤, 바뀐 상태를 토론방 상태 topic으로 STOMP broadcast 한다.
 * 클라이언트는 그 토픽을 구독해 실시간으로 대기방 상태를 갱신한다. 행위자는 CurrentUserIdProvider 로 식별된다(로컬:
 * 더미 헤더, 운영: JWT).
 */
@RestController
@RequiredArgsConstructor
public class WaitingRoomController implements WaitingRoomApiSpec {

    private final WaitingRoomService waitingRoomService;
    private final DebateRoomStatePublisher statePublisher;
    private final DebateStartService debateStartService;
    private final DebateStageTransitionService stageTransitionService;
    private final DebateControlService debateControlService;

    @Override
    public ResponseEntity<WaitingRoomStateRes> getState(Long debateRoomId) {
        return ResponseEntity.ok(waitingRoomService.getState(debateRoomId));
    }

    @Override
    public ResponseEntity<WaitingRoomStateRes> enter(Long debateRoomId) {
        return ResponseEntity.ok(publish(waitingRoomService.enter(debateRoomId)));
    }

    @Override
    public ResponseEntity<WaitingRoomStateRes> leave(Long debateRoomId) {
        return ResponseEntity.ok(publish(waitingRoomService.leave(debateRoomId)));
    }

    @Override
    public ResponseEntity<WaitingRoomStateRes> becomeSpectator(Long debateRoomId) {
        return ResponseEntity.ok(
            publish(waitingRoomService.becomeSpectator(debateRoomId)));
    }

    @Override
    public ResponseEntity<WaitingRoomStateRes> toggleSpectator(Long debateRoomId) {
        return ResponseEntity.ok(
            publish(waitingRoomService.toggleSpectator(debateRoomId)));
    }

    @Override
    public ResponseEntity<WaitingRoomStateRes> selectRole(
        Long debateRoomId, SelectRoleReq request) {
        return ResponseEntity.ok(
            publish(
                waitingRoomService.selectRole(
                    debateRoomId, request.getStepOrder(), request.getSide())));
    }

    @Override
    public ResponseEntity<WaitingRoomStateRes> releaseRole(
        Long debateRoomId, SelectRoleReq request) {
        return ResponseEntity.ok(
            publish(
                waitingRoomService.releaseRole(
                    debateRoomId, request.getStepOrder(), request.getSide())));
    }

    @Override
    public ResponseEntity<WaitingRoomStateRes> resetSelection(Long debateRoomId) {
        return ResponseEntity.ok(
            publish(waitingRoomService.resetSelection(debateRoomId)));
    }

    @Override
    public ResponseEntity<WaitingRoomStateRes> ready(Long debateRoomId, ReadyReq request) {
        return ResponseEntity.ok(
            publish(waitingRoomService.ready(debateRoomId, request.getReady())));
    }

    @Override
    public ResponseEntity<WaitingRoomStateRes> start(Long debateRoomId) {
        return ResponseEntity.ok(debateStartService.start(debateRoomId));
    }

    @Override
    public ResponseEntity<WaitingRoomStateRes> advance(Long debateRoomId) {
        return ResponseEntity.ok(stageTransitionService.advanceByCurrentSpeaker(debateRoomId));
    }

    @Override
    public ResponseEntity<WaitingRoomStateRes> pause(Long debateRoomId) {
        return ResponseEntity.ok(debateControlService.pause(debateRoomId));
    }

    @Override
    public ResponseEntity<WaitingRoomStateRes> resume(Long debateRoomId) {
        return ResponseEntity.ok(debateControlService.resume(debateRoomId));
    }

    @Override
    public ResponseEntity<WaitingRoomStateRes> setParticipantMedia(
        Long debateRoomId, Long userId, MediaControlReq request) {
        return ResponseEntity.ok(
            debateControlService.setParticipantMedia(debateRoomId, userId, request));
    }

    private WaitingRoomStateRes publish(WaitingRoomStateRes state) {
        statePublisher.publish(DebateRoomStateEventType.WAITING_ROOM_UPDATED, state);
        return state;
    }
}
