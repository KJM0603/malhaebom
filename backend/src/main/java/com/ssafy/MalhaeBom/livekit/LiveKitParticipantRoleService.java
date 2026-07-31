package com.ssafy.MalhaeBom.livekit;

import com.ssafy.MalhaeBom.livekit.exception.LiveKitControlException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Redis 역할 변경과 함께 현재 LiveKit 연결의 publish 권한을 회수하거나 복구한다. */
@Service
@RequiredArgsConstructor
public class LiveKitParticipantRoleService {

  private final LiveKitTokenService tokenService;
  private final LiveKitRoomAdminClient roomAdminClient;
  private final LiveKitTrackRegistryService trackRegistryService;

  public void revokeParticipantConnection(Long debateRoomId, Long userId) {
    String roomName = tokenService.roomName(debateRoomId);
    String identity = tokenService.identity(userId);
    boolean connected = isConnected(roomName, identity);
    if (connected && !roomAdminClient.updateParticipantPermission(roomName, identity, false)) {
      throw new LiveKitControlException("관전자 전환을 위한 LiveKit 권한 회수에 실패했습니다.");
    }
    trackRegistryService.delete(debateRoomId, userId);
  }

  public void restoreParticipantConnection(Long debateRoomId, Long userId) {
    String roomName = tokenService.roomName(debateRoomId);
    String identity = tokenService.identity(userId);
    if (isConnected(roomName, identity)
        && !roomAdminClient.updateParticipantPermission(roomName, identity, true)) {
      throw new LiveKitControlException("LiveKit 참가자 권한 복구에 실패했습니다.");
    }
  }

  private boolean isConnected(String roomName, String identity) {
    return roomAdminClient.listParticipants(roomName).stream()
        .anyMatch(participant -> identity.equals(participant.getIdentity()));
  }
}
