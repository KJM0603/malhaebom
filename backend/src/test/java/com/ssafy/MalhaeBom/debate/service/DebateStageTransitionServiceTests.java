package com.ssafy.MalhaeBom.debate.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.debate.domain.DebateRoom;
import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.domain.DebateTranscript;
import com.ssafy.MalhaeBom.debate.dto.response.DebateRoomStateEventType;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateScheduleIndex;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomSessionRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateTranscriptRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

class DebateStageTransitionServiceTests {

    private final CurrentUserIdProvider currentUserIdProvider = Mockito.mock(CurrentUserIdProvider.class);
    private final DebateRoomRepository roomRepository = Mockito.mock(DebateRoomRepository.class);
    private final DebateRoomSessionRepository sessionRepository =
        Mockito.mock(DebateRoomSessionRepository.class);
    private final DebateScheduleIndex scheduleIndex = Mockito.mock(DebateScheduleIndex.class);
    private final DebateStageDeadlineSynchronizer stageDeadlineSynchronizer =
        Mockito.mock(DebateStageDeadlineSynchronizer.class);
    private final DebateMediaReconcileSynchronizer mediaReconcileSynchronizer =
        Mockito.mock(DebateMediaReconcileSynchronizer.class);
    private final DebateTranscriptRepository transcriptRepository =
        Mockito.mock(DebateTranscriptRepository.class);
    private final DebateRoomStatePublisher statePublisher = Mockito.mock(DebateRoomStatePublisher.class);
    private final DebateControlExecutor controlExecutor = Mockito.mock(DebateControlExecutor.class);
    private final DebateRoomAccessService roomAccessService = Mockito.mock(DebateRoomAccessService.class);
    private final com.ssafy.MalhaeBom.recording.RecorderTransitionDispatcher recorderDispatcher =
        Mockito.mock(com.ssafy.MalhaeBom.recording.RecorderTransitionDispatcher.class);
    private final com.ssafy.MalhaeBom.recording.RecorderProperties recorderProperties =
        new com.ssafy.MalhaeBom.recording.RecorderProperties(
            "http://ai", "be-ai", "ai-be",
            2_000, 10_000, 2, 500, 1_000, 1, 300, 250);
    private final DebateStageTransitionService service = new DebateStageTransitionService(
        currentUserIdProvider,
        roomRepository,
        sessionRepository,
        scheduleIndex,
        stageDeadlineSynchronizer,
        mediaReconcileSynchronizer,
        transcriptRepository,
        new DebateStateMachine(),
        statePublisher,
        controlExecutor,
        new DebateRoomLockRegistry(),
        roomAccessService,
        transactionManager(),
        recorderDispatcher,
        recorderProperties);

    @BeforeEach
    void setUp() {
        when(transcriptRepository.findAllByDebateRoomIdAndStageOrderAndUserIdIn(
            any(), anyInt(), any()))
            .thenReturn(List.of());
        when(controlExecutor.apply(any(), any())).thenReturn(true);
        when(controlExecutor.compensate(any(), any())).thenReturn(true);
        when(roomAccessService.canAccess(any(), any())).thenReturn(true);
        when(recorderDispatcher.dispatch(any(), any(), anyLong(), any(), any(), anyBoolean()))
            .thenReturn(true);
        when(scheduleIndex.findDueStages(anyLong(), anyInt())).thenReturn(List.of());
    }

    @Test
    void advancesSingleCurrentSpeakerBeforeTheTimerExpires() {
        DebateRoomSession session = session();
        DebateTranscript currentTranscript = DebateTranscript.create(
            1L,
            LocalDateTime.of(2026, 1, 1, 0, 0),
            LocalDateTime.of(2026, 1, 1, 0, 1));
        DebateTranscript nextTranscript = DebateTranscript.create(
            2L,
            LocalDateTime.of(2026, 1, 1, 0, 1),
            LocalDateTime.of(2026, 1, 1, 0, 2));
        when(currentUserIdProvider.currentUserId()).thenReturn(1L);
        when(sessionRepository.findById(10L)).thenReturn(Optional.of(session));
        when(transcriptRepository.findAllByDebateRoomIdAndStageOrderAndUserIdIn(
            eq(10L), eq(1), any()))
            .thenReturn(List.of(currentTranscript));
        when(transcriptRepository.findAllByDebateRoomIdAndStageOrderAndUserIdIn(
            eq(10L), eq(2), any()))
            .thenReturn(List.of(nextTranscript));

        var state = service.advanceByCurrentSpeaker(10L);

        assertThat(state.getStatus()).isEqualTo(DebateRoomSession.STATUS_IN_PROGRESS);
        assertThat(state.getCurrentStageOrder()).isEqualTo(2);
        assertThat(state.getCurrentSpeakerIds()).containsExactly("2");
        verify(controlExecutor).apply(any(), any());
        verify(statePublisher).publish(
            eq(DebateRoomStateEventType.TURN_STARTED), any());
        verify(sessionRepository).save(session);
        verify(stageDeadlineSynchronizer).synchronize(session);
        verify(mediaReconcileSynchronizer, never()).remove(10L);
        assertThat(currentTranscript.getEndedAt()).isEqualTo(nextTranscript.getSpokenAt());
        assertThat(nextTranscript.getEndedAt())
            .isEqualTo(nextTranscript.getSpokenAt().plusSeconds(60));
    }

    @Test
    void rejectsManualAdvanceWhenMultipleSpeakersShareTheStage() {
        DebateRoomSession session = session();
        session.beginSpeech(5, 1_000L);
        session.beginPreparing(1, List.of(1L, 2L), 0, 2_000L);
        session.beginSpeech(5, 2_000L);
        when(currentUserIdProvider.currentUserId()).thenReturn(1L);
        when(sessionRepository.findById(10L)).thenReturn(Optional.of(session));

        assertThatThrownBy(() -> service.advanceByCurrentSpeaker(10L))
            .isInstanceOf(BusinessException.class)
            .extracting(exception -> ((BusinessException) exception).errorCode())
            .isEqualTo(ErrorCode.DEBATE_EARLY_ADVANCE_NOT_ALLOWED);
    }

    @Test
    void rejectsManualAdvanceFromNonCurrentSpeaker() {
        DebateRoomSession session = session();
        when(currentUserIdProvider.currentUserId()).thenReturn(2L);
        when(sessionRepository.findById(10L)).thenReturn(Optional.of(session));

        assertThatThrownBy(() -> service.advanceByCurrentSpeaker(10L))
            .isInstanceOf(BusinessException.class)
            .extracting(exception -> ((BusinessException) exception).errorCode())
            .isEqualTo(ErrorCode.DEBATE_NOT_CURRENT_SPEAKER);
    }

    @Test
    void finalizesRoomAndPublishesFinishedStateAfterTheLastStage() {
        DebateRoomSession session = finalStageSession();
        DebateRoom room = DebateRoom.builder().id(10L).build();
        when(currentUserIdProvider.currentUserId()).thenReturn(1L);
        when(sessionRepository.findById(10L)).thenReturn(Optional.of(session));
        when(roomRepository.findById(10L)).thenReturn(Optional.of(room));

        var state = service.advanceByCurrentSpeaker(10L);

        assertThat(state.getStatus()).isEqualTo(DebateRoomSession.STATUS_FINISHED);
        assertThat(room.getEndedAt()).isNotNull();
        verify(roomRepository).save(room);
        verify(stageDeadlineSynchronizer).synchronize(session);
        verify(mediaReconcileSynchronizer).remove(10L);
        verify(statePublisher).publish(
            eq(DebateRoomStateEventType.DEBATE_FINISHED), any());
    }

    @Test
    void advancesOnlyTheRoomsReturnedByTheDeadlineIndex() {
        DebateRoomSession session = session();
        session.beginPreparing(1, List.of(1L), 0, 0L);
        when(scheduleIndex.findDueStages(anyLong(), eq(100))).thenReturn(List.of(10L));
        when(sessionRepository.findById(10L)).thenReturn(Optional.of(session));

        service.advanceExpiredStages();

        assertThat(session.getStatus()).isEqualTo(DebateRoomSession.STATUS_IN_PROGRESS);
        assertThat(session.getCurrentStageOrder()).isEqualTo(1);
        verify(statePublisher).publish(eq(DebateRoomStateEventType.TURN_STARTED), any());
        verify(sessionRepository).save(session);
        verify(stageDeadlineSynchronizer).synchronize(session);
        verify(sessionRepository, never()).findAll();
    }

    @Test
    void doesNotLoadSessionsOrReapplyMediaWhenNoDeadlineIsDue() {
        when(scheduleIndex.findDueStages(anyLong(), eq(100))).thenReturn(List.of());

        service.advanceExpiredStages();

        verify(sessionRepository, never()).findAll();
        verify(sessionRepository, never()).findById(anyLong());
        verify(controlExecutor, never()).enforceCurrentPolicy(any());
        verify(controlExecutor, never()).apply(any(), any());
    }

    @Test
    void removesAPausedSessionReturnedByAStaleDueEntry() {
        DebateRoomSession session = session();
        session.beginSpeech(60, 0L);
        session.pause(1_000L);
        when(scheduleIndex.findDueStages(anyLong(), eq(100))).thenReturn(List.of(10L));
        when(sessionRepository.findById(10L)).thenReturn(Optional.of(session));

        service.advanceExpiredStages();

        verify(stageDeadlineSynchronizer).synchronize(session);
        verify(controlExecutor, never()).enforceCurrentPolicy(any());
        verify(controlExecutor, never()).apply(any(), any());
    }

    @Test
    void removesADeadlineEntryWhenItsSessionNoLongerExists() {
        when(scheduleIndex.findDueStages(anyLong(), eq(100))).thenReturn(List.of(99L));
        when(sessionRepository.findById(99L)).thenReturn(Optional.empty());

        service.advanceExpiredStages();

        verify(stageDeadlineSynchronizer).remove(99L);
        verify(controlExecutor, never()).apply(any(), any());
    }

    @Test
    void overwritesAStaleDueScoreWithTheCurrentFutureDeadline() {
        DebateRoomSession session = session();
        when(scheduleIndex.findDueStages(anyLong(), eq(100))).thenReturn(List.of(10L));
        when(sessionRepository.findById(10L)).thenReturn(Optional.of(session));

        service.advanceExpiredStages();

        verify(stageDeadlineSynchronizer).synchronize(session);
        verify(controlExecutor, never()).apply(any(), any());
    }

    @Test
    void rejectsManualAdvanceAfterTheSpeakerLosesGroupAccess() {
        when(currentUserIdProvider.currentUserId()).thenReturn(1L);
        when(roomAccessService.canAccess(10L, 1L)).thenReturn(false);

        assertThatThrownBy(() -> service.advanceByCurrentSpeaker(10L))
            .isInstanceOf(BusinessException.class)
            .extracting(exception -> ((BusinessException) exception).errorCode())
            .isEqualTo(ErrorCode.FORBIDDEN);

        verify(sessionRepository, never()).findById(10L);
    }

    @Test
    void backsOffAutomaticTransitionAfterMediaControlFailure() {
        DebateRoomSession firstAttempt = expiredPreparingSession();
        DebateRoomSession secondAttempt = expiredPreparingSession();
        when(scheduleIndex.findDueStages(anyLong(), eq(100))).thenReturn(List.of(10L));
        when(sessionRepository.findById(10L))
            .thenReturn(Optional.of(firstAttempt), Optional.of(secondAttempt));
        when(controlExecutor.apply(any(), any())).thenReturn(false);

        service.advanceExpiredStages();
        service.advanceExpiredStages();

        verify(controlExecutor, times(1)).apply(any(), any());
        verify(controlExecutor, times(1)).compensate(any(), any());
        verify(stageDeadlineSynchronizer, never()).synchronize(any());
        verify(stageDeadlineSynchronizer, times(2)).scheduleAt(eq(10L), anyLong());
    }

    @Test
    void continuesWithTheNextDueRoomWhenOneRoomFails() {
        DebateRoomSession nextRoom = expiredPreparingSession(20L);
        when(scheduleIndex.findDueStages(anyLong(), eq(100))).thenReturn(List.of(10L, 20L));
        when(sessionRepository.findById(10L)).thenThrow(new IllegalStateException("redis read failed"));
        when(sessionRepository.findById(20L)).thenReturn(Optional.of(nextRoom));

        service.advanceExpiredStages();

        verify(stageDeadlineSynchronizer).scheduleAt(eq(10L), anyLong());
        verify(sessionRepository).save(nextRoom);
        verify(statePublisher).publish(eq(DebateRoomStateEventType.TURN_STARTED), any());
    }

    @Test
    void restoresMediaAndDoesNotSaveRedisWhenRelationalCommitFails() {
        PlatformTransactionManager failingManager = mock(PlatformTransactionManager.class);
        TransactionStatus transactionStatus = mock(TransactionStatus.class);
        when(failingManager.getTransaction(any())).thenReturn(transactionStatus);
        Mockito.doThrow(new IllegalStateException("commit failed"))
            .when(failingManager)
            .commit(transactionStatus);
        DebateStageTransitionService failingService =
            new DebateStageTransitionService(
                currentUserIdProvider,
                roomRepository,
                sessionRepository,
                scheduleIndex,
                stageDeadlineSynchronizer,
                mediaReconcileSynchronizer,
                transcriptRepository,
                new DebateStateMachine(),
                statePublisher,
                controlExecutor,
                new DebateRoomLockRegistry(),
                roomAccessService,
                failingManager,
                recorderDispatcher,
                recorderProperties);
        DebateRoomSession session = session();
        when(currentUserIdProvider.currentUserId()).thenReturn(1L);
        when(sessionRepository.findById(10L)).thenReturn(Optional.of(session));

        assertThatThrownBy(() -> failingService.advanceByCurrentSpeaker(10L))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("commit failed");

        verify(controlExecutor).compensate(any(), any());
        verify(sessionRepository, never()).save(session);
        verify(stageDeadlineSynchronizer, never()).synchronize(any());
        verify(statePublisher, never()).publish(any(), any());
    }

    private DebateRoomSession session() {
        return session(10L);
    }

    private DebateRoomSession session(long debateRoomId) {
        return DebateRoomSession.builder()
            .debateRoomId(debateRoomId)
            .status(DebateRoomSession.STATUS_IN_PROGRESS)
            .prepBetweenEnabled(false)
            .currentStageOrder(1)
            .currentSpeakerIds(List.of(1L))
            .stageEndsAtEpochMillis(System.currentTimeMillis() + 60_000L)
            .steps(List.of(
                DebateRoomSession.Step.builder()
                    .order(1)
                    .side("pro")
                    .label("찬성 입론")
                    .seconds(60L)
                    .build(),
                DebateRoomSession.Step.builder()
                    .order(2)
                    .side("con")
                    .label("반대 입론")
                    .seconds(60L)
                    .build()))
            .roleAssignments(List.of(
                DebateRoomSession.RoleAssignment.builder()
                    .stepOrder(1)
                    .side("pro")
                    .roleLabel("찬성 입론")
                    .userId(1L)
                    .build(),
                DebateRoomSession.RoleAssignment.builder()
                    .stepOrder(2)
                    .side("con")
                    .roleLabel("반대 입론")
                    .userId(2L)
                    .build()))
            .members(List.of(
                DebateRoomSession.Member.builder()
                    .userId(1L)
                    .userName("user-1")
                    .role(DebateRoomSession.ROLE_PARTICIPANT)
                    .team("pro")
                    .build(),
                DebateRoomSession.Member.builder()
                    .userId(2L)
                    .userName("user-2")
                    .role(DebateRoomSession.ROLE_PARTICIPANT)
                    .team("con")
                    .build()))
            .build();
    }

    private DebateRoomSession finalStageSession() {
        return DebateRoomSession.builder()
            .debateRoomId(10L)
            .status(DebateRoomSession.STATUS_IN_PROGRESS)
            .prepBetweenEnabled(false)
            .currentStageOrder(1)
            .currentSpeakerIds(List.of(1L))
            .stageEndsAtEpochMillis(System.currentTimeMillis() + 60_000L)
            .steps(List.of(
                DebateRoomSession.Step.builder()
                    .order(1)
                    .side("pro")
                    .label("찬성 입론")
                    .seconds(60L)
                    .build()))
            .roleAssignments(List.of(
                DebateRoomSession.RoleAssignment.builder()
                    .stepOrder(1)
                    .side("pro")
                    .roleLabel("찬성 입론")
                    .userId(1L)
                    .build()))
            .members(List.of(
                DebateRoomSession.Member.builder()
                    .userId(1L)
                    .userName("user-1")
                    .role(DebateRoomSession.ROLE_PARTICIPANT)
                    .team("pro")
                    .build()))
            .build();
    }

    private DebateRoomSession expiredPreparingSession() {
        return expiredPreparingSession(10L);
    }

    private DebateRoomSession expiredPreparingSession(long debateRoomId) {
        DebateRoomSession session = session(debateRoomId);
        session.beginPreparing(1, List.of(1L), 0, 0L);
        return session;
    }

    private static PlatformTransactionManager transactionManager() {
        PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
        when(transactionManager.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
        return transactionManager;
    }
}
