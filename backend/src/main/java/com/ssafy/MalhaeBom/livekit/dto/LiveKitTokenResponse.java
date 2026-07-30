package com.ssafy.MalhaeBom.livekit.dto;

/** Frontend가 LiveKit에 접속할 때 사용하는 공개 접속 정보와 일회성 JWT. */
public record LiveKitTokenResponse(
    String serverUrl,
    String token,
    String roomName,
    String identity,
    long expiresInSeconds) {}
