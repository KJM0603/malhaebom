package com.ssafy.MalhaeBom.livekit.controller;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.common.response.ApiResponse;
import com.ssafy.MalhaeBom.livekit.LiveKitProperties;
import com.ssafy.MalhaeBom.livekit.LiveKitTokenService;
import com.ssafy.MalhaeBom.livekit.ParticipantType;
import com.ssafy.MalhaeBom.livekit.dto.LiveKitTokenRequest;
import com.ssafy.MalhaeBom.livekit.dto.LiveKitTokenResponse;
import jakarta.validation.Valid;
import java.util.Locale;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 실제 토론 API가 연결되기 전 로컬 Frontend의 LiveKit 접속을 검증하는 개발용 Controller. */
@RestController
@RequestMapping("/api/dev/livekit")
@ConditionalOnProperty(
    name = "app.dummy-auth.enabled", havingValue = "true")
public class LiveKitDevController {

  private final CurrentUserIdProvider currentUserIdProvider;
  private final LiveKitTokenService liveKitTokenService;
  private final LiveKitProperties liveKitProperties;

  public LiveKitDevController(
      CurrentUserIdProvider currentUserIdProvider,
      LiveKitTokenService liveKitTokenService,
      LiveKitProperties liveKitProperties) {
    this.currentUserIdProvider = currentUserIdProvider;
    this.liveKitTokenService = liveKitTokenService;
    this.liveKitProperties = liveKitProperties;
  }

  @PostMapping("/token")
  public ApiResponse<LiveKitTokenResponse> createToken(
      @Valid @RequestBody LiveKitTokenRequest request) {
    Long userId = currentUserIdProvider.currentUserId();
    ParticipantType participantType = parseParticipantType(request.participantType());
    String token =
        liveKitTokenService.createJoinToken(request.debateRoomId(), userId, participantType);

    return ApiResponse.success(
        new LiveKitTokenResponse(
            liveKitProperties.serverUrl(),
            token,
            liveKitTokenService.roomName(request.debateRoomId()),
            liveKitTokenService.identity(userId),
            liveKitProperties.tokenTtlSeconds()));
  }

  private ParticipantType parseParticipantType(String value) {
    try {
      return ParticipantType.valueOf(value.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException exception) {
      throw new BusinessException(ErrorCode.INVALID_REQUEST);
    }
  }
}
