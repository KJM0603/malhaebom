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

/**
 * Redis 토론 상태를 LiveKit 트랙의 mute 상태로 반영한다. audio는 발언자 정책(WAITING 전원,
 * IN_PROGRESS 현재 발언자만 unmute)을 따르고, video는 참여자 화면이 항상 보이도록 FINISHED 전까지
 * unmute를 유지한다. 담당 교사 관전자는 일시정지 중에만 publish 권한과 트랙을 허용한다.
 */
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

      boolean teacherSpectator = session.isTeacherSpectator(userId);
      if (teacherSpectator) {
        boolean canPublish = session.isTeacherSpectatorMediaEnabled(userId);
        if (!hasPublishPermission(participant, canPublish)
            && !roomAdminClient.updateParticipantPermission(roomName, identity, canPublish)) {
          failedUserIds.add(userId);
          continue;
        }
        if (!canPublish) {
          trackRegistryService.delete(session.getDebateRoomId(), userId);
          continue;
        }
      }

      LiveKitTrackRegistry registry =
          trackRegistryService.mergeVisibleTracks(session.getDebateRoomId(), userId, participant);
      if (!teacherSpectator && !registry.hasRequiredMediaTracks()) {
        failedUserIds.add(userId);
        continue;
      }

      boolean success =
          applyTrackPolicy(
              roomName,
              identity,
              participant,
              registry,
              !session.isAudioEnabled(userId),
              !session.isVideoEnabled(userId));
      if (!success) {
        failedUserIds.add(userId);
      } else if (DebateRoomSession.STATUS_FINISHED.equals(session.getStatus())) {
        trackRegistryService.delete(session.getDebateRoomId(), userId);
      }
    }

    return new Result(failedUserIds, disconnectedUserIds);
  }

  /** Applies one teacher-selected media state without requiring the other track to exist. */
  public boolean applyParticipantTrackPolicy(
      DebateRoomSession session, Long userId, boolean audio) {
    String roomName = tokenService.roomName(session.getDebateRoomId());
    String identity = tokenService.identity(userId);
    LivekitModels.ParticipantInfo participant = connectedParticipants(
        roomAdminClient.listParticipants(roomName)).get(identity);
    if (participant == null) {
      // The override is persisted in the room session and will be applied on reconnect.
      return true;
    }

    LiveKitTrackRegistry registry = trackRegistryService.mergeVisibleTracks(
        session.getDebateRoomId(), userId, participant);
    String trackSid = audio ? registry.getAudioTrackSid() : registry.getVideoTrackSid();
    if (!hasText(trackSid)) {
      return true;
    }
    LivekitModels.TrackInfo visibleTrack = participant.getTracksList().stream()
        .filter(track -> trackSid.equals(track.getSid()))
        .findFirst()
        .orElse(null);
    boolean muted = audio ? !session.isAudioEnabled(userId) : !session.isVideoEnabled(userId);
    if (visibleTrack != null && visibleTrack.getMuted() == muted) {
      return true;
    }
    return mutePublishedTrack(roomName, identity, trackSid, muted);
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
      boolean audioMuted,
      boolean videoMuted) {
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
      boolean muted = isAudioTrack(trackSid, visibleTrack, registry) ? audioMuted : videoMuted;
      if (visibleTrack != null && visibleTrack.getMuted() == muted) {
        continue;
      }
      success &= mutePublishedTrack(roomName, identity, trackSid, muted);
    }
    return success;
  }

  private boolean isAudioTrack(
      String trackSid, LivekitModels.TrackInfo visibleTrack, LiveKitTrackRegistry registry) {
    if (trackSid.equals(registry.getAudioTrackSid())) {
      return true;
    }
    if (trackSid.equals(registry.getVideoTrackSid())) {
      return false;
    }
    return visibleTrack != null && visibleTrack.getType() == LivekitModels.TrackType.AUDIO;
  }

  private boolean isAudioOrVideo(LivekitModels.TrackInfo track) {
    return track.getType() == LivekitModels.TrackType.AUDIO
        || track.getType() == LivekitModels.TrackType.VIDEO;
  }

  private boolean hasText(String value) {
    return value != null && !value.isBlank();
  }

  private boolean hasPublishPermission(
      LivekitModels.ParticipantInfo participant, boolean expectedCanPublish) {
    LivekitModels.ParticipantPermission permission = participant.getPermission();
    return permission != null && permission.getCanPublish() == expectedCanPublish;
  }

  private boolean shouldUnmuteAudio(DebateRoomSession session, Long userId) {
    return DebateRoomSession.STATUS_WAITING.equals(session.getStatus())
        || (DebateRoomSession.STATUS_IN_PROGRESS.equals(session.getStatus())
            && session.getCurrentSpeakerIds().contains(userId));
  }

  /** 카메라는 토론 내내 켜 두고, 토론이 끝났을 때만 video track을 mute한다. */
  private boolean shouldMuteVideo(DebateRoomSession session) {
    return DebateRoomSession.STATUS_FINISHED.equals(session.getStatus());
  }
}
