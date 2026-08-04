package com.ssafy.MalhaeBom.debate.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.debate.domain.DebateRoleDefinition;
import com.ssafy.MalhaeBom.debate.domain.DebateRoom;
import com.ssafy.MalhaeBom.debate.domain.DebateRoomRole;
import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.domain.DebateTranscript;
import com.ssafy.MalhaeBom.debate.domain.DebateTranscriptStatus;
import com.ssafy.MalhaeBom.debate.repository.DebateRoleDefinitionRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRoleRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomSessionRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateTranscriptRepository;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

class DebateStartServiceTests {

  private final CurrentUserIdProvider currentUserIdProvider = mock(CurrentUserIdProvider.class);
  private final UserRepository userRepository = mock(UserRepository.class);
  private final DebateRoomRepository roomRepository = mock(DebateRoomRepository.class);
  private final DebateRoomSessionRepository sessionRepository =
      mock(DebateRoomSessionRepository.class);
  private final DebateRoleDefinitionRepository definitionRepository =
      mock(DebateRoleDefinitionRepository.class);
  private final DebateRoomRoleRepository roomRoleRepository =
      mock(DebateRoomRoleRepository.class);
  private final DebateTranscriptRepository transcriptRepository =
      mock(DebateTranscriptRepository.class);
  private final DebateRoomStatePublisher statePublisher = mock(DebateRoomStatePublisher.class);
  private final DebateControlExecutor controlExecutor = mock(DebateControlExecutor.class);
  private final DebateStageDeadlineSynchronizer stageDeadlineSynchronizer =
      mock(DebateStageDeadlineSynchronizer.class);
  private final DebateRoomAccessService accessService = mock(DebateRoomAccessService.class);
  private final com.ssafy.MalhaeBom.recording.RecorderSessionService recorderSessionService =
      mock(com.ssafy.MalhaeBom.recording.RecorderSessionService.class);

  @Test
  void commitsRelationalSnapshotBeforePublishingRedisStartState() {
    PlatformTransactionManager transactionManager = successfulTransactionManager();
    DebateStartService service = service(transactionManager);
    DebateRoomSession session = stubReadyRoom();

    service.start(10L);

    InOrder order = inOrder(transactionManager, sessionRepository, stageDeadlineSynchronizer);
    order.verify(transactionManager).commit(any());
    order.verify(sessionRepository).save(session);
    order.verify(stageDeadlineSynchronizer).synchronize(session);
    assertThat(session.getStatus()).isEqualTo(DebateRoomSession.STATUS_PREPARING);
    verify(statePublisher).publish(any(), any());
  }

  @Test
  void startsWhenHostIsSpectatingAndAnotherParticipantOwnsTheRole() {
    DebateStartService service = service(successfulTransactionManager());
    DebateRoomSession session = stubReadyRoom();

    session.becomeSpectator(1L, "host", 1);
    session.enter(2L, "participant", 1);
    session.selectSlot(2L, 1);

    service.start(10L);

    assertThat(session.getStatus()).isEqualTo(DebateRoomSession.STATUS_PREPARING);
    verify(recorderSessionService).prepare(eq(10L), anyString(), eq(List.of(2L)));
    verify(statePublisher).publish(any(), any());
  }

  @Test
  void rejectsStartWhenAnyRoleAssignmentIsUnassignedBeforeSideEffects() {
    PlatformTransactionManager transactionManager = successfulTransactionManager();
    DebateStartService service = service(transactionManager);
    DebateRoomSession session = stubReadyRoom();
    session.getRoleAssignments().add(
        DebateRoomSession.RoleAssignment.builder()
            .stepOrder(1)
            .side(DebateRoomSession.SIDE_CON)
            .roleLabel("unassigned")
            .build());

    assertThatThrownBy(() -> service.start(10L))
        .isInstanceOf(com.ssafy.MalhaeBom.common.exception.BusinessException.class)
        .extracting(exception -> ((com.ssafy.MalhaeBom.common.exception.BusinessException) exception)
            .errorCode())
        .isEqualTo(com.ssafy.MalhaeBom.common.exception.ErrorCode.DEBATE_START_NOT_READY);

    verify(recorderSessionService, never()).prepare(any(), any(), any());
    verify(transactionManager, never()).getTransaction(any());
    verify(sessionRepository, never()).save(any());
    verify(statePublisher, never()).publish(any(), any());
  }

  @Test
  void restoresMediaAndLeavesRedisWaitingWhenRelationalCommitFails() {
    PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
    TransactionStatus transactionStatus = mock(TransactionStatus.class);
    when(transactionManager.getTransaction(any())).thenReturn(transactionStatus);
    org.mockito.Mockito.doThrow(new IllegalStateException("commit failed"))
        .when(transactionManager)
        .commit(transactionStatus);
    DebateStartService service = service(transactionManager);
    DebateRoomSession session = stubReadyRoom();
    when(controlExecutor.compensate(any(), any())).thenReturn(true);

    assertThatThrownBy(() -> service.start(10L))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("commit failed");

    verify(controlExecutor).compensate(any(), any());
    verify(sessionRepository, never()).save(session);
    verify(stageDeadlineSynchronizer, never()).synchronize(any());
    verify(statePublisher, never()).publish(any(), any());
  }

  @Test
  void rejectsHostWhoNoLongerBelongsToTheRoomGroup() {
    DebateStartService service = service(successfulTransactionManager());
    stubReadyRoom();
    when(accessService.canAccess(10L, 1L)).thenReturn(false);

    assertThatThrownBy(() -> service.start(10L))
        .isInstanceOf(com.ssafy.MalhaeBom.common.exception.BusinessException.class);

    verify(controlExecutor, never()).applyOrThrow(any(), any());
    verify(recorderSessionService, never()).prepare(any(), any(), any());
  }

  @Test
  void duplicateStartDoesNotPrepareOrCancelTheActiveRecorder() {
    DebateStartService service = service(successfulTransactionManager());
    DebateRoomSession session = stubReadyRoom();

    service.start(10L);
    assertThatThrownBy(() -> service.start(10L))
        .isInstanceOf(com.ssafy.MalhaeBom.common.exception.BusinessException.class);

    verify(recorderSessionService, times(1)).prepare(any(), any(), any());
    verify(recorderSessionService, never()).cancel(any(), any(), any());
    assertThat(session.getStatus()).isEqualTo(DebateRoomSession.STATUS_PREPARING);
  }

  @Test
  void rejectsNonHostBeforeRecorderOrRelationalSideEffects() {
    PlatformTransactionManager transactionManager = successfulTransactionManager();
    DebateStartService service = service(transactionManager);
    stubReadyRoom();
    when(currentUserIdProvider.currentUserId()).thenReturn(2L);
    when(userRepository.findById(2L)).thenReturn(Optional.of(
        new User(2L, 2_002L, "member@example.com")));
    when(accessService.canAccess(10L, 2L)).thenReturn(true);

    assertThatThrownBy(() -> service.start(10L))
        .isInstanceOf(com.ssafy.MalhaeBom.common.exception.BusinessException.class)
        .extracting(exception -> ((com.ssafy.MalhaeBom.common.exception.BusinessException) exception)
            .errorCode())
        .isEqualTo(com.ssafy.MalhaeBom.common.exception.ErrorCode.FORBIDDEN);

    verify(recorderSessionService, never()).prepare(any(), any(), any());
    verify(recorderSessionService, never()).cancel(any(), any(), any());
    verify(transactionManager, never()).getTransaction(any());
    verify(sessionRepository, never()).save(any());
    verify(roomRoleRepository, never()).save(any());
    verify(transcriptRepository, never()).save(any());
  }

  @Test
  void rejectsInvalidRecorderConfigurationBeforePreparingWorker() {
    DebateStartService service = service(successfulTransactionManager());
    DebateRoomSession session = stubReadyRoom();
    session.getSteps().get(0).setSide("neutral");

    assertThatThrownBy(() -> service.start(10L))
        .isInstanceOf(com.ssafy.MalhaeBom.common.exception.BusinessException.class)
        .extracting(exception -> ((com.ssafy.MalhaeBom.common.exception.BusinessException) exception)
            .errorCode())
        .isEqualTo(com.ssafy.MalhaeBom.common.exception.ErrorCode.DEBATE_RECORDER_MANIFEST_INVALID);

    verify(recorderSessionService, never()).prepare(any(), any(), any());
    verify(transcriptRepository, never()).save(any());
  }

  @Test
  void resetsAllPendingStartRecordsBeforeRecreatingCurrentAssignment() {
    DebateStartService service = service(successfulTransactionManager());
    stubReadyRoom();
    DebateRoomRole existingRole = mock(DebateRoomRole.class);
    when(existingRole.getId()).thenReturn(90L);
    when(existingRole.getDebateRoleDefinitionId()).thenReturn(91L);
    com.ssafy.MalhaeBom.debate.domain.DebateTranscript existingTranscript =
        com.ssafy.MalhaeBom.debate.domain.DebateTranscript.create(
            90L, java.time.LocalDateTime.now(), java.time.LocalDateTime.now().plusMinutes(1));
    when(roomRoleRepository.existsByDebateRoomId(10L)).thenReturn(true);
    when(roomRoleRepository.findAllByDebateRoomId(10L)).thenReturn(List.of(existingRole));
    when(transcriptRepository.findAllByDebateRoomRoleIdIn(List.of(90L)))
        .thenReturn(List.of(existingTranscript));
    when(transcriptRepository.findRecorderProjectionByDebateRoomId(10L))
        .thenReturn(List.of());

    service.start(10L);

    verify(transcriptRepository).deleteAllInBatch(List.of(existingTranscript));
    verify(roomRoleRepository).deleteAllInBatch(List.of(existingRole));
    verify(definitionRepository).deleteAllByIdInBatch(List.of(91L));
  }

  @Test
  void rejectsRetrySnapshotWhenAnyTranscriptAlreadyStarted() {
    DebateStartService service = service(successfulTransactionManager());
    stubReadyRoom();
    DebateRoomRole existingRole = mock(DebateRoomRole.class);
    when(existingRole.getId()).thenReturn(90L);
    DebateTranscript existingTranscript = DebateTranscript.create(
        90L, java.time.LocalDateTime.now(), java.time.LocalDateTime.now().plusMinutes(1));
    existingTranscript.markRecording();
    when(roomRoleRepository.existsByDebateRoomId(10L)).thenReturn(true);
    when(roomRoleRepository.findAllByDebateRoomId(10L)).thenReturn(List.of(existingRole));
    when(transcriptRepository.findAllByDebateRoomRoleIdIn(List.of(90L)))
        .thenReturn(List.of(existingTranscript));

    assertThatThrownBy(() -> service.start(10L))
        .isInstanceOf(com.ssafy.MalhaeBom.common.exception.BusinessException.class)
        .extracting(exception -> ((com.ssafy.MalhaeBom.common.exception.BusinessException) exception)
            .errorCode())
        .isEqualTo(com.ssafy.MalhaeBom.common.exception.ErrorCode.DEBATE_START_SNAPSHOT_CONFLICT);

    verify(recorderSessionService, never()).prepare(any(), any(), any());
    verify(transcriptRepository, never()).deleteAllInBatch(any());
    verify(roomRoleRepository, never()).deleteAllInBatch(any());
  }

  @Test
  @SuppressWarnings({"rawtypes", "unchecked"})
  void sendsTopicFormatTeamAndRoleInRecorderActivation() {
    DebateStartService service = service(successfulTransactionManager());
    stubReadyRoom();
    DebateTranscriptRepository.RecorderTranscriptProjection projection =
        mock(DebateTranscriptRepository.RecorderTranscriptProjection.class);
    when(projection.getTranscriptId()).thenReturn(101L);
    when(projection.getUserId()).thenReturn(1L);
    when(projection.getStageOrder()).thenReturn(1);
    when(projection.getRecordingId()).thenReturn("recording-101");
    when(projection.getStatus()).thenReturn(DebateTranscriptStatus.RECORDING);
    when(projection.getTeam()).thenReturn("pro");
    when(projection.getRole()).thenReturn("찬성 입론");
    when(transcriptRepository.findRecorderProjectionByDebateRoomId(10L))
        .thenReturn(List.of(projection));

    service.start(10L);

    ArgumentCaptor<List> turns = ArgumentCaptor.forClass(List.class);
    verify(recorderSessionService).activate(
        eq(10L), anyString(), eq("학교 휴대폰 사용"), eq("minsa"),
        anyLong(), anyLong(), turns.capture());
    com.ssafy.MalhaeBom.recording.RecorderClient.Turn turn =
        (com.ssafy.MalhaeBom.recording.RecorderClient.Turn) turns.getValue().get(0);
    assertThat(turn.transcriptId()).isEqualTo(101L);
    assertThat(turn.userId()).isEqualTo(1L);
    assertThat(turn.team()).isEqualTo("pro");
    assertThat(turn.role()).isEqualTo("찬성 입론");
  }

  private DebateStartService service(PlatformTransactionManager transactionManager) {
    return new DebateStartService(
        currentUserIdProvider,
        userRepository,
        roomRepository,
        sessionRepository,
        stageDeadlineSynchronizer,
        definitionRepository,
        roomRoleRepository,
        transcriptRepository,
        new DebateStateMachine(),
        statePublisher,
        controlExecutor,
        new DebateRoomLockRegistry(),
        accessService,
        transactionManager,
        recorderSessionService,
        new com.ssafy.MalhaeBom.recording.RecorderProperties(
            "http://ai:8000", "backend-to-ai", "ai-to-backend",
            2_000, 10_000, 2, 500, 1_000, 1, 300, 250));
  }

  private DebateRoomSession stubReadyRoom() {
    User user = new User(1L, 1_001L, "host@example.com");
    DebateRoom room =
        DebateRoom.builder()
            .id(10L)
            .hostUserId(1L)
            .groupId(30L)
            .debateTopic("학교 휴대폰 사용")
            .debateType("minsa")
            .build();
    DebateRoomSession session =
        DebateRoomSession.builder()
            .debateRoomId(10L)
            .hostUserId(1L)
            .debateType("minsa")
            .participantCount(1)
            .status(DebateRoomSession.STATUS_WAITING)
            .steps(
                List.of(
                    DebateRoomSession.Step.builder()
                        .order(1)
                        .side("pro")
                        .label("찬성 입론")
                        .seconds(60)
                        .build()))
            .roleAssignments(
                new ArrayList<>(List.of(
                    DebateRoomSession.RoleAssignment.builder()
                        .stepOrder(1)
                        .side("pro")
                        .roleLabel("찬성 입론")
                        .userId(1L)
                        .build())))
            .members(
                new ArrayList<>(List.of(
                    DebateRoomSession.Member.builder()
                        .userId(1L)
                        .userName("방장")
                        .role(DebateRoomSession.ROLE_PARTICIPANT)
                        .team("pro")
                        .build())))
            .build();
    when(currentUserIdProvider.currentUserId()).thenReturn(1L);
    when(userRepository.findById(1L)).thenReturn(Optional.of(user));
    when(roomRepository.findById(10L)).thenReturn(Optional.of(room));
    when(sessionRepository.findById(10L)).thenReturn(Optional.of(session));
    when(accessService.canAccess(10L, 1L)).thenReturn(true);
    when(roomRoleRepository.existsByDebateRoomId(10L)).thenReturn(false);
    when(definitionRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    when(roomRoleRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    return session;
  }

  private PlatformTransactionManager successfulTransactionManager() {
    PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
    when(transactionManager.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
    return transactionManager;
  }
}
