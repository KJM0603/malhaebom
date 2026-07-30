package com.ssafy.MalhaeBom.debate.controller;

import com.ssafy.MalhaeBom.debate.controller.api.DebateRoomApiSpec;
import com.ssafy.MalhaeBom.debate.dto.request.DebateRoomCreateReq;
import com.ssafy.MalhaeBom.debate.dto.response.DebateRoomCommonRes;
import com.ssafy.MalhaeBom.debate.dto.response.DebateRoomListRes;
import com.ssafy.MalhaeBom.debate.service.DebateRoomService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class DebateRoomController implements DebateRoomApiSpec {

    private final DebateRoomService debateRoomService;

    @Override
    public ResponseEntity<DebateRoomCommonRes> createDebateRoom(DebateRoomCreateReq request) {

        return ResponseEntity.status(HttpStatus.CREATED)
            .body(debateRoomService.createDebateRoom(request));
    }

    @Override
    public ResponseEntity<DebateRoomListRes> readDebateRooms(Long groupId, int page) {

        return ResponseEntity.ok(debateRoomService.readDebateRoomList(groupId, page));
    }

    @Override
    public ResponseEntity<DebateRoomCommonRes> deleteDebateRoom(Long debateRoomId) {

        return ResponseEntity.ok(debateRoomService.deleteDebateRoom(debateRoomId));
    }
}
