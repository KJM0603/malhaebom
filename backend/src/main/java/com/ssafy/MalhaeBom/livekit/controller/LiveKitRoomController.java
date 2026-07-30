package com.ssafy.MalhaeBom.livekit.controller;

import com.ssafy.MalhaeBom.common.response.ApiResponse;
import com.ssafy.MalhaeBom.livekit.LiveKitRoomAccessService;
import com.ssafy.MalhaeBom.livekit.dto.LiveKitTokenResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 인증된 토론 참여자와 그룹 관전자에게 LiveKit 접속 토큰을 발급한다. */
@RestController
@RequestMapping("/api/debate-rooms/{debateRoomId}/livekit")
@RequiredArgsConstructor
public class LiveKitRoomController {

  private final LiveKitRoomAccessService accessService;

  @PostMapping("/token")
  public ApiResponse<LiveKitTokenResponse> createToken(@PathVariable Long debateRoomId) {
    return ApiResponse.success(accessService.issueToken(debateRoomId));
  }
}
