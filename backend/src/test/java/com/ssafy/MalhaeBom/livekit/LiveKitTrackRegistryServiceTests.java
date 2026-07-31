package com.ssafy.MalhaeBom.livekit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import livekit.LivekitModels;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class LiveKitTrackRegistryServiceTests {

  private final LiveKitTrackRegistryRepository repository =
      Mockito.mock(LiveKitTrackRegistryRepository.class);
  private final LiveKitTrackRegistryService service = new LiveKitTrackRegistryService(repository);

  @Test
  void preservesCachedTrackSidsWhenMutedTracksAreAbsentFromParticipantList() {
    LiveKitTrackRegistry previous =
        LiveKitTrackRegistry.of(10L, 1L, "participant-1", "audio-1", "video-1", 1L);
    LivekitModels.ParticipantInfo participant = participant("participant-1", List.of());
    when(repository.findById("10:1")).thenReturn(Optional.of(previous));
    when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

    LiveKitTrackRegistry merged = service.mergeVisibleTracks(10L, 1L, participant);

    assertThat(merged.getParticipantSid()).isEqualTo("participant-1");
    assertThat(merged.getAudioTrackSid()).isEqualTo("audio-1");
    assertThat(merged.getVideoTrackSid()).isEqualTo("video-1");
    assertThat(merged.hasRequiredMediaTracks()).isTrue();
    verify(repository, never()).save(any());
  }

  @Test
  void dropsOldTrackSidsWhenParticipantReconnectsWithANewSid() {
    LiveKitTrackRegistry previous =
        LiveKitTrackRegistry.of(10L, 1L, "old-participant", "old-audio", "old-video", 1L);
    LivekitModels.ParticipantInfo participant = participant("new-participant", List.of());
    when(repository.findById("10:1")).thenReturn(Optional.of(previous));
    when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

    LiveKitTrackRegistry merged = service.mergeVisibleTracks(10L, 1L, participant);

    assertThat(merged.getParticipantSid()).isEqualTo("new-participant");
    assertThat(merged.getAudioTrackSid()).isNull();
    assertThat(merged.getVideoTrackSid()).isNull();
    assertThat(merged.hasRequiredMediaTracks()).isFalse();
  }

  private LivekitModels.ParticipantInfo participant(
      String participantSid, List<LivekitModels.TrackInfo> tracks) {
    LivekitModels.ParticipantInfo participant = Mockito.mock(LivekitModels.ParticipantInfo.class);
    when(participant.getSid()).thenReturn(participantSid);
    when(participant.getTracksList()).thenReturn(tracks);
    return participant;
  }
}
