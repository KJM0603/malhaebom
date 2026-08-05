package com.ssafy.MalhaeBom.livekit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import java.util.List;
import java.util.Set;
import livekit.LivekitModels;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class LiveKitControlServiceTests {

  private final LiveKitTokenService tokenService = Mockito.mock(LiveKitTokenService.class);
  private final LiveKitRoomAdminClient roomAdminClient = Mockito.mock(LiveKitRoomAdminClient.class);
  private final LiveKitTrackRegistryService trackRegistryService =
      Mockito.mock(LiveKitTrackRegistryService.class);
  private LiveKitControlService service;

  @BeforeEach
  void setUp() {
    service = new LiveKitControlService(tokenService, roomAdminClient, trackRegistryService);
    when(tokenService.roomName(10L)).thenReturn("room-10");
    when(tokenService.identity(1L)).thenReturn("user-1");
    when(tokenService.identity(2L)).thenReturn("user-2");
    when(tokenService.identity(3L)).thenReturn("user-3");
    when(tokenService.identity(7L)).thenReturn("user-7");
    when(roomAdminClient.mutePublishedTrack(any(), any(), any(), any(Boolean.class)))
        .thenReturn(true);
    when(roomAdminClient.updateParticipantPermission(any(), any(), anyBoolean())).thenReturn(true);
  }

  @Test
  void unmutesAllSpeakersAndMutesTheRestWithoutChangingPublishPermission() {
    LivekitModels.ParticipantInfo user1 = participant("user-1");
    LivekitModels.ParticipantInfo user2 = participant("user-2");
    LivekitModels.ParticipantInfo user3 = participant("user-3");
    when(roomAdminClient.listParticipants("room-10"))
        .thenReturn(List.of(user1, user2, user3));
    when(trackRegistryService.mergeVisibleTracks(10L, 1L, user1))
        .thenReturn(registry(1L, "audio-1", "video-1"));
    when(trackRegistryService.mergeVisibleTracks(10L, 2L, user2))
        .thenReturn(registry(2L, "audio-2", "video-2"));
    when(trackRegistryService.mergeVisibleTracks(10L, 3L, user3))
        .thenReturn(registry(3L, "audio-3", "video-3"));

    LiveKitControlPort.Result result =
        service.apply(session(List.of(1L, 3L), DebateRoomSession.STATUS_IN_PROGRESS),
        Set.of(1L, 2L, 3L));

    assertThat(result.failedUserIds()).isEmpty();
    assertThat(result.disconnectedUserIds()).isEmpty();
    verify(roomAdminClient).mutePublishedTrack("room-10", "user-1", "audio-1", false);
    verify(roomAdminClient).mutePublishedTrack("room-10", "user-1", "video-1", false);
    verify(roomAdminClient).mutePublishedTrack("room-10", "user-2", "audio-2", true);
    verify(roomAdminClient).mutePublishedTrack("room-10", "user-2", "video-2", false);
    verify(roomAdminClient).mutePublishedTrack("room-10", "user-3", "audio-3", false);
    verify(roomAdminClient).mutePublishedTrack("room-10", "user-3", "video-3", false);
  }

  @Test
  void keepsParticipantInFailedListWhenRequiredTrackIsMissing() {
    LivekitModels.ParticipantInfo user1 = participant("user-1");
    when(roomAdminClient.listParticipants("room-10")).thenReturn(List.of(user1));
    when(trackRegistryService.mergeVisibleTracks(10L, 1L, user1))
        .thenReturn(registry(1L, "audio-1", null));

    LiveKitControlPort.Result result =
        service.apply(
            session(List.of(1L), DebateRoomSession.STATUS_IN_PROGRESS), Set.of(1L));

    assertThat(result.failedUserIds()).containsExactly(1L);
    assertThat(result.disconnectedUserIds()).isEmpty();
    verify(roomAdminClient, never()).mutePublishedTrack(any(), any(), any(), any(Boolean.class));
  }

  @Test
  void deletesTrackRegistryAfterSuccessfulFinish() {
    LivekitModels.ParticipantInfo user1 = participant("user-1");
    when(roomAdminClient.listParticipants("room-10")).thenReturn(List.of(user1));
    when(trackRegistryService.mergeVisibleTracks(10L, 1L, user1))
        .thenReturn(registry(1L, "audio-1", "video-1"));

    LiveKitControlPort.Result result =
        service.apply(
            session(List.of(), DebateRoomSession.STATUS_FINISHED), Set.of(1L));

    assertThat(result.failedUserIds()).isEmpty();
    assertThat(result.disconnectedUserIds()).isEmpty();
    verify(trackRegistryService).delete(10L, 1L);
    verify(roomAdminClient).mutePublishedTrack("room-10", "user-1", "audio-1", true);
    verify(roomAdminClient).mutePublishedTrack("room-10", "user-1", "video-1", true);
  }

  @Test
  void keepsWaitingRoomParticipantTracksUnmuted() {
    LivekitModels.ParticipantInfo user1 = participant("user-1");
    when(roomAdminClient.listParticipants("room-10")).thenReturn(List.of(user1));
    when(trackRegistryService.mergeVisibleTracks(10L, 1L, user1))
        .thenReturn(registry(1L, "audio-1", "video-1"));

    LiveKitControlPort.Result result =
        service.apply(session(List.of(), DebateRoomSession.STATUS_WAITING), Set.of(1L));

    assertThat(result.failedUserIds()).isEmpty();
    verify(roomAdminClient).mutePublishedTrack("room-10", "user-1", "audio-1", false);
    verify(roomAdminClient).mutePublishedTrack("room-10", "user-1", "video-1", false);
  }

  @Test
  void classifiesMissingParticipantAsDisconnectedAndCleansFinishedRegistry() {
    when(roomAdminClient.listParticipants("room-10")).thenReturn(List.of());

    LiveKitControlPort.Result result =
        service.apply(
            session(List.of(), DebateRoomSession.STATUS_FINISHED), Set.of(1L));

    assertThat(result.failedUserIds()).isEmpty();
    assertThat(result.disconnectedUserIds()).containsExactly(1L);
    verify(trackRegistryService).delete(10L, 1L);
  }

  @Test
  void enforcesEveryVisibleMediaTrackAndSkipsTracksAlreadyInTheTargetState() {
    LivekitModels.TrackInfo audio = track("audio-1", LivekitModels.TrackType.AUDIO, false);
    LivekitModels.TrackInfo video = track("video-1", LivekitModels.TrackType.VIDEO, true);
    LivekitModels.TrackInfo screen = track("screen-1", LivekitModels.TrackType.VIDEO, false);
    LivekitModels.ParticipantInfo user1 =
        participant("user-1", List.of(audio, video, screen));
    when(roomAdminClient.listParticipants("room-10")).thenReturn(List.of(user1));
    when(trackRegistryService.mergeVisibleTracks(10L, 1L, user1))
        .thenReturn(registry(1L, "audio-1", "video-1"));

    LiveKitControlPort.Result result =
        service.apply(
            session(List.of(), DebateRoomSession.STATUS_IN_PROGRESS), Set.of(1L));

    assertThat(result.failedUserIds()).isEmpty();
    verify(roomAdminClient).mutePublishedTrack("room-10", "user-1", "audio-1", true);
    verify(roomAdminClient).mutePublishedTrack("room-10", "user-1", "video-1", false);
    verify(roomAdminClient, never())
        .mutePublishedTrack(any(), any(), Mockito.eq("screen-1"), any(Boolean.class));
  }

  @Test
  void keepsCameraOnAndMutesMicrophoneWhilePreparing() {
    LivekitModels.TrackInfo audio = track("audio-1", LivekitModels.TrackType.AUDIO, false);
    LivekitModels.TrackInfo video = track("video-1", LivekitModels.TrackType.VIDEO, false);
    LivekitModels.ParticipantInfo user1 = participant("user-1", List.of(audio, video));
    when(roomAdminClient.listParticipants("room-10")).thenReturn(List.of(user1));
    when(trackRegistryService.mergeVisibleTracks(10L, 1L, user1))
        .thenReturn(registry(1L, "audio-1", "video-1"));

    LiveKitControlPort.Result result =
        service.apply(
            session(List.of(1L), DebateRoomSession.STATUS_PREPARING), Set.of(1L));

    assertThat(result.failedUserIds()).isEmpty();
    verify(roomAdminClient).mutePublishedTrack("room-10", "user-1", "audio-1", true);
    verify(roomAdminClient, never())
        .mutePublishedTrack(any(), any(), Mockito.eq("video-1"), any(Boolean.class));
  }

  @Test
  void appliesTeacherMediaOverridesBeforeTheDefaultDebatePolicy() {
    LivekitModels.TrackInfo audio = track("audio-1", LivekitModels.TrackType.AUDIO, true);
    LivekitModels.TrackInfo video = track("video-1", LivekitModels.TrackType.VIDEO, false);
    LivekitModels.ParticipantInfo user1 = participant("user-1", List.of(audio, video));
    when(roomAdminClient.listParticipants("room-10")).thenReturn(List.of(user1));
    when(trackRegistryService.mergeVisibleTracks(10L, 1L, user1))
        .thenReturn(registry(1L, "audio-1", "video-1"));

    DebateRoomSession session = session(List.of(), DebateRoomSession.STATUS_IN_PROGRESS);
    session.setMediaOverride(1L, true, true);
    session.setMediaOverride(1L, false, false);

    LiveKitControlPort.Result result = service.apply(session, Set.of(1L));

    assertThat(result.failedUserIds()).isEmpty();
    verify(roomAdminClient).mutePublishedTrack("room-10", "user-1", "audio-1", false);
    verify(roomAdminClient).mutePublishedTrack("room-10", "user-1", "video-1", true);
  }

  @Test
  void appliesOneMediaOverrideEvenWhenTheOtherTrackIsMissing() {
    LivekitModels.TrackInfo video = track("video-1", LivekitModels.TrackType.VIDEO, false);
    LivekitModels.ParticipantInfo user1 = participant("user-1", List.of(video));
    when(roomAdminClient.listParticipants("room-10")).thenReturn(List.of(user1));
    when(trackRegistryService.mergeVisibleTracks(10L, 1L, user1))
        .thenReturn(registry(1L, null, "video-1"));

    DebateRoomSession session = session(List.of(), DebateRoomSession.STATUS_IN_PROGRESS);
    session.setMediaOverride(1L, false, false);

    assertThat(service.applyParticipantTrackPolicy(session, 1L, false)).isTrue();
    verify(roomAdminClient).mutePublishedTrack("room-10", "user-1", "video-1", true);
  }

  @Test
  void grantsTeacherSpectatorPublishOnlyWhilePaused() {
    LivekitModels.TrackInfo audio = track("audio-7", LivekitModels.TrackType.AUDIO, true);
    LivekitModels.TrackInfo video = track("video-7", LivekitModels.TrackType.VIDEO, true);
    LivekitModels.ParticipantInfo teacher = participant("user-7", List.of(audio, video));
    when(teacher.getPermission()).thenReturn(permission(false), permission(true));
    when(teacher.getTracksList()).thenReturn(List.of(audio, video), List.of());
    when(roomAdminClient.listParticipants("room-10")).thenReturn(List.of(teacher));
    when(trackRegistryService.mergeVisibleTracks(10L, 7L, teacher))
        .thenReturn(registry(7L, "audio-7", "video-7"));

    DebateRoomSession session = DebateRoomSession.builder()
        .debateRoomId(10L)
        .teacherUserId(7L)
        .status(DebateRoomSession.STATUS_IN_PROGRESS)
        .paused(true)
        .members(List.of(
            DebateRoomSession.Member.builder()
                .userId(7L)
                .role(DebateRoomSession.ROLE_SPECTATOR)
                .build()))
        .build();

    assertThat(service.apply(session, Set.of(7L)).failedUserIds()).isEmpty();
    verify(roomAdminClient).updateParticipantPermission("room-10", "user-7", true);
    verify(roomAdminClient).mutePublishedTrack("room-10", "user-7", "audio-7", false);
    verify(roomAdminClient).mutePublishedTrack("room-10", "user-7", "video-7", false);

    session.resume(1_000L);
    assertThat(service.apply(session, Set.of(7L)).failedUserIds()).isEmpty();
    verify(roomAdminClient).updateParticipantPermission("room-10", "user-7", false);
    verify(trackRegistryService).delete(10L, 7L);
    verify(roomAdminClient, never())
        .mutePublishedTrack("room-10", "user-7", "audio-7", true);
    verify(roomAdminClient, never())
        .mutePublishedTrack("room-10", "user-7", "video-7", true);
  }

  @Test
  void skipsTeacherPermissionRequestWhenPublishPermissionAlreadyMatches() {
    LivekitModels.TrackInfo audio = track("audio-7", LivekitModels.TrackType.AUDIO, true);
    LivekitModels.TrackInfo video = track("video-7", LivekitModels.TrackType.VIDEO, true);
    LivekitModels.ParticipantInfo teacher = participant("user-7", List.of(audio, video));
    when(teacher.getPermission()).thenReturn(permission(true));
    when(roomAdminClient.listParticipants("room-10")).thenReturn(List.of(teacher));
    when(trackRegistryService.mergeVisibleTracks(10L, 7L, teacher))
        .thenReturn(registry(7L, "audio-7", "video-7"));

    DebateRoomSession session = DebateRoomSession.builder()
        .debateRoomId(10L)
        .teacherUserId(7L)
        .status(DebateRoomSession.STATUS_IN_PROGRESS)
        .paused(true)
        .members(List.of(
            DebateRoomSession.Member.builder()
                .userId(7L)
                .role(DebateRoomSession.ROLE_SPECTATOR)
                .build()))
        .build();

    assertThat(service.apply(session, Set.of(7L)).failedUserIds()).isEmpty();
    verify(roomAdminClient, never())
        .updateParticipantPermission("room-10", "user-7", true);
  }

  @Test
  void keepsTeacherRegistryWhenPermissionRevocationFails() {
    LivekitModels.ParticipantInfo teacher = participant("user-7");
    when(teacher.getPermission()).thenReturn(permission(true));
    when(roomAdminClient.listParticipants("room-10")).thenReturn(List.of(teacher));
    when(roomAdminClient.updateParticipantPermission("room-10", "user-7", false))
        .thenReturn(false);

    DebateRoomSession session = DebateRoomSession.builder()
        .debateRoomId(10L)
        .teacherUserId(7L)
        .status(DebateRoomSession.STATUS_IN_PROGRESS)
        .paused(true)
        .members(List.of(
            DebateRoomSession.Member.builder()
                .userId(7L)
                .role(DebateRoomSession.ROLE_SPECTATOR)
                .build()))
        .build();

    session.resume(1_000L);
    LiveKitControlPort.Result result = service.apply(session, Set.of(7L));

    assertThat(result.failedUserIds()).containsExactly(7L);
    verify(trackRegistryService, never()).delete(10L, 7L);
  }

  private LivekitModels.ParticipantInfo participant(String identity) {
    return participant(identity, List.of());
  }

  private LivekitModels.ParticipantInfo participant(
      String identity, List<LivekitModels.TrackInfo> tracks) {
    LivekitModels.ParticipantInfo participant = Mockito.mock(LivekitModels.ParticipantInfo.class);
    when(participant.getIdentity()).thenReturn(identity);
    when(participant.getSid()).thenReturn("sid-" + identity);
    when(participant.getTracksList()).thenReturn(tracks);
    return participant;
  }

  private LivekitModels.TrackInfo track(
      String sid, LivekitModels.TrackType type, boolean muted) {
    LivekitModels.TrackInfo track = Mockito.mock(LivekitModels.TrackInfo.class);
    when(track.getSid()).thenReturn(sid);
    when(track.getType()).thenReturn(type);
    when(track.getMuted()).thenReturn(muted);
    return track;
  }

  private LiveKitTrackRegistry registry(Long userId, String audioSid, String videoSid) {
    return LiveKitTrackRegistry.of(10L, userId, "sid-user-" + userId, audioSid, videoSid, 1L);
  }

  private LivekitModels.ParticipantPermission permission(boolean canPublish) {
    return LivekitModels.ParticipantPermission.newBuilder()
        .setCanPublish(canPublish)
        .build();
  }

  private DebateRoomSession session(List<Long> speakerIds, String status) {
    return DebateRoomSession.builder()
        .debateRoomId(10L)
        .status(status)
        .currentSpeakerIds(speakerIds)
        .build();
  }
}
