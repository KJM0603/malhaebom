package com.ssafy.MalhaeBom.livekit;

import com.ssafy.MalhaeBom.livekit.exception.LiveKitConfigurationException;
import io.livekit.server.AccessToken;
import io.livekit.server.CanPublish;
import io.livekit.server.CanPublishData;
import io.livekit.server.CanSubscribe;
import io.livekit.server.RoomJoin;
import io.livekit.server.RoomName;
import org.springframework.stereotype.Service;

/** 첫 참가자의 접속으로 LiveKit 방이 자동 생성되도록 접속 토큰을 만든다. */
@Service
public class LiveKitTokenService {

  private static final String ROOM_NAME_PREFIX = "malhaebom-debate-";
  private static final String IDENTITY_PREFIX = "user-";

  private final LiveKitProperties properties;

  public LiveKitTokenService(LiveKitProperties properties) {
    this.properties = properties;
  }

  /**
   * 토론방 ID에 대응하는 LiveKit room join 토큰을 생성한다.
   *
   * <p>LiveKit은 이 토큰으로 첫 참가자가 접속하는 순간 해당 room을 자동 생성한다. Backend는
   * LiveKit RoomService의 createRoom API를 호출하지 않는다.
   */
  public String createJoinToken(Long debateRoomId, Long userId, ParticipantType participantType) {
    return createJoinToken(
        debateRoomId,
        userId,
        participantType,
        participantType == ParticipantType.PARTICIPANT || participantType == ParticipantType.TEACHER);
  }

  /** Creates a subscribe-only token for the server-side recorder participant. */
  public String createRecorderJoinToken(Long debateRoomId, String recorderIdentity) {
    if (debateRoomId == null || debateRoomId <= 0 || recorderIdentity == null
        || recorderIdentity.isBlank()) {
      throw new IllegalArgumentException("recorder identity and debateRoomId are required");
    }
    validateProperties();
    AccessToken token = new AccessToken(properties.apiKey(), properties.apiSecret());
    token.setIdentity(recorderIdentity);
    token.setTtl(properties.tokenTtlSeconds() * 1000L);
    token.addGrants(new RoomJoin(true), new RoomName(roomName(debateRoomId)),
        new CanPublish(false), new CanSubscribe(true), new CanPublishData(false));
    return token.toJwt();
  }

  /** 현재 토론 상태를 반영해 참가자의 송출 권한을 제한한 토큰을 발급한다. */
  public String createJoinToken(
      Long debateRoomId, Long userId, ParticipantType participantType, boolean canPublish) {
    validateRequest(debateRoomId, userId, participantType);
    validateProperties();

    AccessToken token = new AccessToken(properties.apiKey(), properties.apiSecret());
    token.setIdentity(identity(userId));
    token.setTtl(properties.tokenTtlSeconds() * 1000L);
    boolean publishAllowed = canPublish &&
        (participantType == ParticipantType.PARTICIPANT || participantType == ParticipantType.TEACHER);
    token.addGrants(
        new RoomJoin(true),
        new RoomName(roomName(debateRoomId)),
        new CanPublish(publishAllowed),
        new CanSubscribe(true),
        new CanPublishData(publishAllowed));

    return token.toJwt();
  }

  public String roomName(Long debateRoomId) {
    if (debateRoomId == null || debateRoomId <= 0) {
      throw new IllegalArgumentException("debateRoomId는 양수여야 합니다.");
    }
    return ROOM_NAME_PREFIX + debateRoomId;
  }

  public String identity(Long userId) {
    if (userId == null || userId <= 0) {
      throw new IllegalArgumentException("userId는 양수여야 합니다.");
    }
    return IDENTITY_PREFIX + userId;
  }

  private void validateRequest(
      Long debateRoomId, Long userId, ParticipantType participantType) {
    if (debateRoomId == null || debateRoomId <= 0) {
      throw new IllegalArgumentException("debateRoomId는 양수여야 합니다.");
    }
    if (userId == null || userId <= 0) {
      throw new IllegalArgumentException("userId는 양수여야 합니다.");
    }
    if (participantType == null) {
      throw new IllegalArgumentException("participantType은 필수입니다.");
    }
  }

  private void validateProperties() {
    if (isBlank(properties.apiKey()) || isBlank(properties.apiSecret())) {
      throw new LiveKitConfigurationException(
          "LIVEKIT_API_KEY와 LIVEKIT_API_SECRET 설정이 필요합니다.");
    }
    if (properties.tokenTtlSeconds() <= 0) {
      throw new LiveKitConfigurationException("LIVEKIT_TOKEN_TTL_SECONDS는 양수여야 합니다.");
    }
    if (isBlank(properties.serverUrl())) {
      throw new LiveKitConfigurationException("LIVEKIT_URL 설정이 필요합니다.");
    }
  }

  private boolean isBlank(String value) {
    return value == null || value.isBlank();
  }
}
