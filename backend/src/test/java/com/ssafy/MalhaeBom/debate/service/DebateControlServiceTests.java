package com.ssafy.MalhaeBom.debate.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.debate.domain.DebateRoom;
import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.dto.request.MediaControlReq;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomSessionRepository;
import com.ssafy.MalhaeBom.group.repository.LearningGroupRepository;
import com.ssafy.MalhaeBom.livekit.LiveKitControlService;
import com.ssafy.MalhaeBom.recording.RecorderTransitionDispatcher;
import com.ssafy.MalhaeBom.recording.RecorderDeadlineService;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.domain.UserRole;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DebateControlServiceTests {

  private final CurrentUserIdProvider currentUserIdProvider = mock(CurrentUserIdProvider.class);
  private final UserRepository userRepository = mock(UserRepository.class);
  private final DebateRoomRepository roomRepository = mock(DebateRoomRepository.class);
  private final DebateRoomSessionRepository sessionRepository = mock(DebateRoomSessionRepository.class);
  private final DebateStageDeadlineSynchronizer stageDeadlineSynchronizer =
      mock(DebateStageDeadlineSynchronizer.class);
  private final LearningGroupRepository learningGroupRepository = mock(LearningGroupRepository.class);
  private final DebateRoomStatePublisher statePublisher = mock(DebateRoomStatePublisher.class);
  private final RecorderTransitionDispatcher recorderDispatcher = mock(RecorderTransitionDispatcher.class);
  private final RecorderDeadlineService recorderDeadlineService = mock(RecorderDeadlineService.class);
  private final LiveKitControlService liveKitControlService = mock(LiveKitControlService.class);
  private final DebateControlExecutor controlExecutor = mock(DebateControlExecutor.class);
  private final DebateControlService service = new DebateControlService(
      currentUserIdProvider,
      userRepository,
      roomRepository,
      sessionRepository,
      stageDeadlineSynchronizer,
      learningGroupRepository,
      new DebateRoomLockRegistry(),
      statePublisher,
      recorderDispatcher,
      recorderDeadlineService,
      liveKitControlService,
      controlExecutor);

  private final User teacher = new User(1L, 1_001L, "teacher@example.com");

  @BeforeEach
  void setUp() {
    teacher.completeOnboarding("teacher", 1, UserRole.ROLE_TEACHER);
    when(currentUserIdProvider.currentUserId()).thenReturn(1L);
    when(userRepository.findById(1L)).thenReturn(Optional.of(teacher));
    when(roomRepository.findById(10L)).thenReturn(
        Optional.of(DebateRoom.builder().id(10L).groupId(30L).build()));
    when(learningGroupRepository.existsByGroupIdAndOwnerUserId(30L, 1L)).thenReturn(true);
    when(recorderDispatcher.pause(anyLong(), any(), anyLong(), any())).thenReturn(true);
    when(recorderDispatcher.resume(anyLong(), any(), anyLong(), any())).thenReturn(true);
    when(controlExecutor.apply(any(), any())).thenReturn(true);
    when(liveKitControlService.applyParticipantTrackPolicy(any(), anyLong(), anyBoolean()))
        .thenReturn(true);
  }

  @Test
  void pausesAndResumesTimersOnlyAfterRecorderControlSucceeds() {
    DebateRoomSession session = activeSession();
    when(sessionRepository.findById(10L)).thenReturn(Optional.of(session));

    assertThat(service.pause(10L).isPaused()).isTrue();
    assertThat(session.getStateVersion()).isEqualTo(1L);
    verify(recorderDispatcher).pause(anyLong(), any(), anyLong(), any());

    assertThat(service.resume(10L).isPaused()).isFalse();
    assertThat(session.getStateVersion()).isEqualTo(2L);
    verify(recorderDispatcher).resume(anyLong(), any(), anyLong(), any());
    verify(recorderDeadlineService).extendNonTerminalDeadlines(anyLong(), anyLong());
    verify(sessionRepository, org.mockito.Mockito.times(2)).save(session);
    verify(stageDeadlineSynchronizer, org.mockito.Mockito.times(2)).synchronize(session);
  }

  @Test
  void rejectsControlFromNonTeacherBeforeLoadingTheRoom() {
    User student = new User(1L, 1_001L, "student@example.com");
    student.completeOnboarding("student", 1, UserRole.ROLE_STUDENT);
    when(userRepository.findById(1L)).thenReturn(Optional.of(student));

    assertThatThrownBy(() -> service.pause(10L))
        .isInstanceOfSatisfying(
            BusinessException.class,
            exception -> assertThat(exception.errorCode()).isEqualTo(ErrorCode.FORBIDDEN));

    verify(roomRepository, never()).findById(10L);
    verify(sessionRepository, never()).findById(10L);
  }

  @Test
  void persistsIndependentParticipantMediaOverrides() {
    DebateRoomSession session = activeSession();
    session.pause(0L);
    when(sessionRepository.findById(10L)).thenReturn(Optional.of(session));

    var state = service.setParticipantMedia(10L, 2L, new MediaControlReq("audio", false));

    assertThat(state.getParticipants()).hasSize(1);
    assertThat(state.getParticipants().get(0).isAudioEnabled()).isFalse();
    assertThat(state.getParticipants().get(0).isVideoEnabled()).isTrue();
    verify(liveKitControlService).applyParticipantTrackPolicy(session, 2L, true);
    verify(sessionRepository).save(session);
    verify(stageDeadlineSynchronizer, never()).synchronize(any());
  }

  @Test
  void rejectsParticipantMediaControlBeforeTheDebateIsPaused() {
    DebateRoomSession session = activeSession();
    when(sessionRepository.findById(10L)).thenReturn(Optional.of(session));

    assertThatThrownBy(
            () -> service.setParticipantMedia(10L, 2L, new MediaControlReq("audio", false)))
        .isInstanceOfSatisfying(
            BusinessException.class,
            exception ->
                assertThat(exception.errorCode())
                    .isEqualTo(ErrorCode.DEBATE_MEDIA_CONTROL_REQUIRES_PAUSE));

    verify(liveKitControlService, never()).applyParticipantTrackPolicy(any(), anyLong(), anyBoolean());
    verify(sessionRepository, never()).save(session);
  }

  private DebateRoomSession activeSession() {
    DebateRoomSession session = DebateRoomSession.builder()
        .debateRoomId(10L)
        .status(DebateRoomSession.STATUS_IN_PROGRESS)
        .recorderSessionId("rec-10")
        .currentSpeakerIds(List.of(2L))
        .members(List.of(
            DebateRoomSession.Member.builder()
                .userId(2L)
                .userName("student")
                .role(DebateRoomSession.ROLE_PARTICIPANT)
                .team(DebateRoomSession.SIDE_PRO)
                .build()))
        .build();
    session.beginSpeech(60, 0L);
    return session;
  }
}
