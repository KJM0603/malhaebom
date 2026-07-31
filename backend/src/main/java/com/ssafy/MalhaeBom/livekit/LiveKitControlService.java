package com.ssafy.MalhaeBom.livekit;

import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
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
  public Result apply(DebateRoomSession session, Set<Long> userIds) {
    if (userIds.isEmpty()) {
      return Result.success();
    }

    String roomName = tokenService.roomName(session.getDebateRoomId());
    Map<String, LivekitModels.ParticipantInfo> connectedParticipants =
        connectedParticipants(roomAdminClient.listParticipants(roomName));
    Set<Long> failedUserIds = new HashSet<>();
    Set<Long> disconnectedUserIds = new HashSet<>();

    for (Long userId : userIds) {
      String identity = tokenService.identity(userId);
      LivekitModels.ParticipantInfo participant = connectedParticipants.get(identity);
      if (participant == null) {
        disconnectedUserIds.add(userId);
        if (DebateRoomSession.STATUS_FINISHED.equals(session.getStatus())) {
          trackRegistryService.delete(session.getDebateRoomId(), userId);
        }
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
          applyTrackPolicy(roomName, identity, participant, registry, !shouldUnmute);
      if (!success) {
        failedUserIds.add(userId);
      } else if (DebateRoomSession.STATUS_FINISHED.equals(session.getStatus())) {
        trackRegistryService.delete(session.getDebateRoomId(), userId);
      }
    }

    return new Result(failedUserIds, disconnectedUserIds);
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

  private boolean applyTrackPolicy(
      String roomName,
      String identity,
      LivekitModels.ParticipantInfo participant,
      LiveKitTrackRegistry registry,
      boolean muted) {
    Map<String, LivekitModels.TrackInfo> visibleMediaTracks = new LinkedHashMap<>();
    participant.getTracksList().stream()
        .filter(this::isAudioOrVideo)
        .filter(track -> hasText(track.getSid()))
        .forEach(track -> visibleMediaTracks.put(track.getSid(), track));

    Set<String> trackSids = new LinkedHashSet<>(visibleMediaTracks.keySet());
    trackSids.add(registry.getAudioTrackSid());
    trackSids.add(registry.getVideoTrackSid());

    boolean success = true;
    for (String trackSid : trackSids) {
      if (!hasText(trackSid)) {
        continue;
      }
      LivekitModels.TrackInfo visibleTrack = visibleMediaTracks.get(trackSid);
      if (visibleTrack != null && visibleTrack.getMuted() == muted) {
        continue;
      }
      success &= mutePublishedTrack(roomName, identity, trackSid, muted);
    }
    return success;
  }

  private boolean isAudioOrVideo(LivekitModels.TrackInfo track) {
    return track.getType() == LivekitModels.TrackType.AUDIO
        || track.getType() == LivekitModels.TrackType.VIDEO;
  }

  private boolean hasText(String value) {
    return value != null && !value.isBlank();
  }

  private boolean shouldUnmute(DebateRoomSession session, Long userId) {
    return DebateRoomSession.STATUS_WAITING.equals(session.getStatus())
        || (DebateRoomSession.STATUS_IN_PROGRESS.equals(session.getStatus())
            && session.getCurrentSpeakerIds().contains(userId));
  }
}
