package com.ssafy.MalhaeBom.livekit;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import livekit.LivekitModels;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** LiveKit 목록에서 보이는 트랙과 mute 직전의 SID를 병합해 Redis에 보관한다. */
@Service
@RequiredArgsConstructor
public class LiveKitTrackRegistryService {

  private final LiveKitTrackRegistryRepository repository;

  public LiveKitTrackRegistry mergeVisibleTracks(
      Long debateRoomId, Long userId, LivekitModels.ParticipantInfo participant) {
    String participantSid = participant.getSid();
    LiveKitTrackRegistry previous =
        repository.findById(LiveKitTrackRegistry.key(debateRoomId, userId)).orElse(null);
    boolean sameParticipant =
        previous != null && Objects.equals(previous.getParticipantSid(), participantSid);

    String visibleAudioSid = findTrackSid(participant.getTracksList(), LivekitModels.TrackType.AUDIO);
    String visibleVideoSid = findTrackSid(participant.getTracksList(), LivekitModels.TrackType.VIDEO);

    LiveKitTrackRegistry merged =
        LiveKitTrackRegistry.of(
            debateRoomId,
            userId,
            participantSid,
            sameParticipant && visibleAudioSid == null
                ? previous.getAudioTrackSid()
                : visibleAudioSid,
            sameParticipant && visibleVideoSid == null
                ? previous.getVideoTrackSid()
                : visibleVideoSid,
            System.currentTimeMillis());
    if (sameParticipant
        && Objects.equals(previous.getAudioTrackSid(), merged.getAudioTrackSid())
        && Objects.equals(previous.getVideoTrackSid(), merged.getVideoTrackSid())) {
      return previous;
    }
    return repository.save(merged);
  }

  public Optional<LiveKitTrackRegistry> find(Long debateRoomId, Long userId) {
    return repository.findById(LiveKitTrackRegistry.key(debateRoomId, userId));
  }

  public void delete(Long debateRoomId, Long userId) {
    repository.deleteById(LiveKitTrackRegistry.key(debateRoomId, userId));
  }

  private String findTrackSid(List<LivekitModels.TrackInfo> tracks, LivekitModels.TrackType type) {
    return tracks.stream()
        .filter(track -> track.getType() == type)
        .map(LivekitModels.TrackInfo::getSid)
        .filter(this::hasText)
        .findFirst()
        .orElse(null);
  }

  private boolean hasText(String value) {
    return value != null && !value.isBlank();
  }
}
