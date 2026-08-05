package com.ssafy.MalhaeBom.livekit;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.redis.core.RedisHash;

/** Mute 이후에도 LiveKit 트랙 SID를 다시 사용할 수 있도록 보관하는 Redis 레지스트리. */
@RedisHash(value = "debate_room_livekit_track", timeToLive = 21_600L)
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class LiveKitTrackRegistry {

  public static final long TTL_SECONDS = 21_600L;

  @Id private String id;

  private Long debateRoomId;

  private Long userId;

  private String participantSid;

  private String audioTrackSid;

  private String videoTrackSid;

  private long updatedAtEpochMillis;

  public static String key(Long debateRoomId, Long userId) {
    return debateRoomId + ":" + userId;
  }

  public static LiveKitTrackRegistry of(
      Long debateRoomId,
      Long userId,
      String participantSid,
      String audioTrackSid,
      String videoTrackSid,
      long updatedAtEpochMillis) {
    return LiveKitTrackRegistry.builder()
        .id(key(debateRoomId, userId))
        .debateRoomId(debateRoomId)
        .userId(userId)
        .participantSid(participantSid)
        .audioTrackSid(audioTrackSid)
        .videoTrackSid(videoTrackSid)
        .updatedAtEpochMillis(updatedAtEpochMillis)
        .build();
  }

  public boolean hasRequiredMediaTracks() {
    return hasText(audioTrackSid) && hasText(videoTrackSid);
  }

  private boolean hasText(String value) {
    return value != null && !value.isBlank();
  }
}
