package com.ssafy.MalhaeBom.livekit;

import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import livekit.LivekitModels;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Redis 토론 상태를 LiveKit audio/video 트랙의 mute 상태로 반영한다. */
@Service
@RequiredArgsConstructor
public class LiveKitControlService implements LiveKitControlPort {

  private final LiveKitTokenService tokenService;
  private final LiveKitRoomAdminClient roomAdminClient;
  private final LiveKitTrackRegistryService trackRegistryService;

  @Override
  public Set<Long> apply(DebateRoomSession session, Set<Long> userIds) {
    if (userIds.isEmpty()) {
      return Set.of();
    }

    String roomName = tokenService.roomName(session.getDebateRoomId());
    Map<String, LivekitModels.ParticipantInfo> connectedParticipants =
        connectedParticipants(roomAdminClient.listParticipants(roomName));
    Set<Long> failedUserIds = new HashSet<>();

    for (Long userId : userIds) {
      String identity = tokenService.identity(userId);
      LivekitModels.ParticipantInfo participant = connectedParticipants.get(identity);
      if (participant == null) {
        failedUserIds.add(userId);
        continue;
      }

      LiveKitTrackRegistry registry =
          trackRegistryService.mergeVisibleTracks(session.getDebateRoomId(), userId, participant);
      if (!registry.hasRequiredMediaTracks()) {
        failedUserIds.add(userId);
        continue;
      }

      boolean shouldUnmute = shouldUnmute(session, userId);
      boolean success =
          mutePublishedTrack(
              roomName, identity, registry.getAudioTrackSid(), !shouldUnmute);
      success &=
          mutePublishedTrack(
              roomName, identity, registry.getVideoTrackSid(), !shouldUnmute);
      if (!success) {
        failedUserIds.add(userId);
      }
    }

    if (failedUserIds.isEmpty() && DebateRoomSession.STATUS_FINISHED.equals(session.getStatus())) {
      userIds.forEach(userId -> trackRegistryService.delete(session.getDebateRoomId(), userId));
    }
    return failedUserIds;
  }

  private Map<String, LivekitModels.ParticipantInfo> connectedParticipants(
      List<LivekitModels.ParticipantInfo> participants) {
    return participants.stream()
        .collect(
            Collectors.toMap(
                LivekitModels.ParticipantInfo::getIdentity,
                Function.identity(),
                (left, right) -> left));
  }

  private boolean mutePublishedTrack(
      String roomName, String identity, String trackSid, boolean muted) {
    return roomAdminClient.mutePublishedTrack(roomName, identity, trackSid, muted);
  }

  private boolean shouldUnmute(DebateRoomSession session, Long userId) {
    return DebateRoomSession.STATUS_IN_PROGRESS.equals(session.getStatus())
        && session.getCurrentSpeakerIds().contains(userId);
  }
}
