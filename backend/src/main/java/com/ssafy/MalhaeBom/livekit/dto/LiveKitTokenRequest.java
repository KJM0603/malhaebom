package com.ssafy.MalhaeBom.livekit.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** 개발용 LiveKit 토큰 발급에 필요한 방과 참가자 권한 정보. */
public record LiveKitTokenRequest(
    @NotNull @Positive Long debateRoomId, @NotBlank String participantType) {}
