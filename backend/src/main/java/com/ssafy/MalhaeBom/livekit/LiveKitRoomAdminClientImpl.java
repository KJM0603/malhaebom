package com.ssafy.MalhaeBom.livekit;

import com.ssafy.MalhaeBom.livekit.exception.LiveKitControlException;
import io.livekit.server.RoomServiceClient;
import java.io.IOException;
import java.util.List;
import livekit.LivekitModels;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import retrofit2.Response;

/** LiveKit Java SDK 호출을 애플리케이션 미디어 제어 경계 뒤에 숨긴다. */
@Service
@RequiredArgsConstructor
public class LiveKitRoomAdminClientImpl implements LiveKitRoomAdminClient {

  private final LiveKitProperties properties;

  @Override
  public List<LivekitModels.ParticipantInfo> listParticipants(String roomName) {
    try {
      Response<List<LivekitModels.ParticipantInfo>> response =
          createClient().listParticipants(roomName).execute();
      if (!response.isSuccessful() || response.body() == null) {
        throw new LiveKitControlException("LiveKit 참가자 목록 조회에 실패했습니다.");
      }
      return response.body();
    } catch (IOException | RuntimeException exception) {
      if (exception instanceof LiveKitControlException liveKitException) {
        throw liveKitException;
      }
      throw new LiveKitControlException("LiveKit 참가자 목록 조회에 실패했습니다.", exception);
    }
  }

  @Override
  public boolean mutePublishedTrack(
      String roomName, String identity, String trackSid, boolean muted) {
    try {
      Response<LivekitModels.TrackInfo> response =
          createClient().mutePublishedTrack(roomName, identity, trackSid, muted).execute();
      return response.isSuccessful();
    } catch (IOException | RuntimeException exception) {
      return false;
    }
  }

  private RoomServiceClient createClient() {
    validateProperties();
    return RoomServiceClient.createClient(
        managementUrl(properties.managementUrl()), properties.apiKey(), properties.apiSecret());
  }

  private void validateProperties() {
    if (isBlank(properties.apiKey()) || isBlank(properties.apiSecret())) {
      throw new LiveKitControlException("LIVEKIT_API_KEY와 LIVEKIT_API_SECRET 설정이 필요합니다.");
    }
    if (isBlank(properties.managementUrl())) {
      throw new LiveKitControlException("LIVEKIT_MANAGEMENT_URL 설정이 필요합니다.");
    }
  }

  private String managementUrl(String serverUrl) {
    String normalized = serverUrl.trim();
    if (normalized.startsWith("ws://")) {
      normalized = "http://" + normalized.substring("ws://".length());
    } else if (normalized.startsWith("wss://")) {
      normalized = "https://" + normalized.substring("wss://".length());
    }
    return normalized.endsWith("/") ? normalized : normalized + "/";
  }

  private boolean isBlank(String value) {
    return value == null || value.isBlank();
  }
}
