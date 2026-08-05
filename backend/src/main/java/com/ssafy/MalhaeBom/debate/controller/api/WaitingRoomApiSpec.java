package com.ssafy.MalhaeBom.debate.controller.api;

import com.ssafy.MalhaeBom.debate.dto.request.ReadyReq;
import com.ssafy.MalhaeBom.debate.dto.request.SelectRoleReq;
import com.ssafy.MalhaeBom.debate.dto.request.MediaControlReq;
import com.ssafy.MalhaeBom.debate.dto.response.WaitingRoomStateRes;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@Tag(name = "WaitingRoom API", description = "토론 대기방 API")
@SecurityRequirement(name = "bearerAuth")
public interface WaitingRoomApiSpec {

    @Operation(summary = "참여자 목록/대기방 상태 조회 API", description = "참여자/관전자/발언 순서/시작가능 여부 등 대기방 전체 상태를 조회한다.")
    @ApiResponse(useReturnTypeSchema = true)
    @GetMapping("/api/debate-rooms/{debateRoomId}/participants")
    ResponseEntity<WaitingRoomStateRes> getState(@PathVariable Long debateRoomId);

    @Operation(summary = "토론방 입장 API", description = "현재 유저를 참여자로 대기방에 입장시킨다.")
    @ApiResponse(useReturnTypeSchema = true)
    @PostMapping("/api/debate-rooms/{debateRoomId}/enter")
    ResponseEntity<WaitingRoomStateRes> enter(@PathVariable Long debateRoomId);

    @Operation(
        summary = "토론방 퇴장 API",
        description = "현재 사용자를 대기방 또는 관전자 목록에서 제거한다. 현재 발언 중인 교사 참여자는 발언 후 퇴장할 수 있다.")
    @ApiResponse(useReturnTypeSchema = true)
    @DeleteMapping("/api/debate-rooms/{debateRoomId}/leave")
    ResponseEntity<WaitingRoomStateRes> leave(@PathVariable Long debateRoomId);

    @Operation(
        summary = "역할 선택 API",
        description = "발언 순서를 선택한다(찬성/반대). 같은 팀 발언 순서는 여러 개 선택 가능하고, 다른 팀 발언 순서는 선택할 수 없다.")
    @ApiResponse(useReturnTypeSchema = true)
    @PostMapping("/api/debate-rooms/{debateRoomId}/role")
    ResponseEntity<WaitingRoomStateRes> selectRole(
        @PathVariable Long debateRoomId, @RequestBody @Valid SelectRoleReq request);

    @Operation(
        summary = "역할 단일 해제 API",
        description = "내가 이미 선택한 발언 순서 하나만 해제한다. 남은 슬롯이 없으면 팀도 해제되고, 준비 상태는 항상 해제된다.")
    @ApiResponse(useReturnTypeSchema = true)
    @PostMapping("/api/debate-rooms/{debateRoomId}/role/release")
    ResponseEntity<WaitingRoomStateRes> releaseRole(
        @PathVariable Long debateRoomId, @RequestBody @Valid SelectRoleReq request);

    @Operation(summary = "역할 다시 선택 API", description = "내가 고른 발언 순서/팀/준비 상태를 일괄 해제한다. (다시 선택하기)")
    @ApiResponse(useReturnTypeSchema = true)
    @PostMapping("/api/debate-rooms/{debateRoomId}/role/reset")
    ResponseEntity<WaitingRoomStateRes> resetSelection(@PathVariable Long debateRoomId);

    @Operation(summary = "관전자로 참여 API", description = "현재 유저를 관전자로 참여시킨다. 참여자였다면 선택한 역할이 해제된다.")
    @ApiResponse(useReturnTypeSchema = true)
    @PostMapping("/api/debate-rooms/{debateRoomId}/spectate")
    ResponseEntity<WaitingRoomStateRes> becomeSpectator(@PathVariable Long debateRoomId);

    @Operation(summary = "관전/참여 전환 API", description = "참여자 <-> 관전자 상태를 토글한다.")
    @ApiResponse(useReturnTypeSchema = true)
    @PatchMapping("/api/debate-rooms/{debateRoomId}/spectate/toggle")
    ResponseEntity<WaitingRoomStateRes> toggleSpectator(@PathVariable Long debateRoomId);

    @Operation(summary = "발언자 준비 완료 API", description = "참여자의 준비 완료/해제 상태를 변경한다. 역할을 선택해야 준비할 수 있다.")
    @ApiResponse(useReturnTypeSchema = true)
    @PostMapping("/api/debate-rooms/{debateRoomId}/ready")
    ResponseEntity<WaitingRoomStateRes> ready(
        @PathVariable Long debateRoomId, @RequestBody @Valid ReadyReq request);

    @Operation(summary = "토론 시작 API", description = "방장만 호출 가능하며, 모든 참여자가 역할을 선택하고 모든 발언 역할이 배정되었을 때 토론을 시작한다.")
    @ApiResponse(useReturnTypeSchema = true)
    @PostMapping("/api/debate-rooms/{debateRoomId}/start")
    ResponseEntity<WaitingRoomStateRes> start(@PathVariable Long debateRoomId);

    @Operation(
        summary = "현재 발언자 단계 종료 API",
        description = "현재 발언자가 다음 단계로 넘깁니다. 동시 발언 단계에서는 제한시간 전환만 허용됩니다.")
    @ApiResponse(useReturnTypeSchema = true)
    @PostMapping("/api/debate-rooms/{debateRoomId}/advance")
    ResponseEntity<WaitingRoomStateRes> advance(@PathVariable Long debateRoomId);

    @Operation(summary = "토론 일시정지", description = "선생님이 타이머와 녹음을 일시정지하고, 교사 관전자의 카메라와 마이크를 활성화합니다.")
    @ApiResponse(useReturnTypeSchema = true)
    @PostMapping("/api/debate-rooms/{debateRoomId}/pause")
    ResponseEntity<WaitingRoomStateRes> pause(@PathVariable Long debateRoomId);

    @Operation(summary = "토론 재개", description = "일시정지된 단계 타이머와 녹음을 다시 시작합니다.")
    @ApiResponse(useReturnTypeSchema = true)
    @PostMapping("/api/debate-rooms/{debateRoomId}/resume")
    ResponseEntity<WaitingRoomStateRes> resume(@PathVariable Long debateRoomId);

    @Operation(summary = "참여자 미디어 제어", description = "일시정지 중인 토론에서 참여자의 미디어를 제어합니다.")
    @ApiResponse(useReturnTypeSchema = true)
    @PatchMapping("/api/debate-rooms/{debateRoomId}/participants/{userId}/media")
    ResponseEntity<WaitingRoomStateRes> setParticipantMedia(
        @PathVariable Long debateRoomId,
        @PathVariable Long userId,
        @RequestBody @Valid MediaControlReq request);
}
