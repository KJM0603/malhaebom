package com.ssafy.MalhaeBom.debate.controller.api;

import com.ssafy.MalhaeBom.debate.dto.request.DebateRoomCreateReq;
import com.ssafy.MalhaeBom.debate.dto.response.DebateRoomCommonRes;
import com.ssafy.MalhaeBom.debate.dto.response.DebateRoomListRes;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

@Tag(name = "DebateRoom API", description = "토론방 API")
@SecurityRequirement(name = "bearerAuth")
public interface DebateRoomApiSpec {

    @Operation(summary = "토론방 생성 API", description = "그룹 소유자(교사) 또는 그룹 구성원(학생)이 토론방을 생성한다.")
    @ApiResponse(useReturnTypeSchema = true)
    @PostMapping("/api/debate-rooms")
    ResponseEntity<DebateRoomCommonRes> createDebateRoom(
        @RequestBody @Valid DebateRoomCreateReq request
    );

    @Operation(
        summary = "토론방 목록 조회 API",
        description = "그룹별 토론방을 조회한다. 페이지당 10개(생성 최신순). 각 방의 진행 상태(status/inProgress)를 함께 반환한다.")
    @ApiResponse(useReturnTypeSchema = true)
    @GetMapping("/api/debate-rooms")
    ResponseEntity<DebateRoomListRes> readDebateRooms(
        @RequestParam Long groupId,
        @RequestParam(defaultValue = "0") int page
    );

    @Operation(
        summary = "토론방 삭제 API",
        description = "토론방을 삭제한다. (명세: PATCH) 삭제 시 접속 중인 참여자와 관전자에게 DEBATE_ABORTED 상태 이벤트를 broadcast한다.")
    @ApiResponse(useReturnTypeSchema = true)
    @PatchMapping("/api/debate-rooms/{debateRoomId}")
    ResponseEntity<DebateRoomCommonRes> deleteDebateRoom(
        @PathVariable Long debateRoomId
    );
}
