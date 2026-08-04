package com.ssafy.MalhaeBom.debate.service;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.debate.domain.DebateRoom;
import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.domain.DebateTranscript;
import com.ssafy.MalhaeBom.debate.dto.response.DebateRoomStateEventType;
import com.ssafy.MalhaeBom.debate.dto.response.WaitingRoomStateRes;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomSessionRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateScheduleIndex;
import com.ssafy.MalhaeBom.debate.repository.DebateTranscriptRepository;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import com.ssafy.MalhaeBom.recording.RecorderTransitionDispatcher;
import com.ssafy.MalhaeBom.recording.RecorderClient;
import com.ssafy.MalhaeBom.recording.RecorderProperties;

/** 자동 만료와 현재 발언자의 수동 단계 전환을 동일한 상태 변경 경로로 처리한다. */
@Service
@RequiredArgsConstructor
@Slf4j
public class DebateStageTransitionService {

    static final int DEFAULT_EXPIRED_STAGE_BATCH_SIZE = 100;

    private final CurrentUserIdProvider currentUserIdProvider;
    private final DebateRoomRepository roomRepository;
    private final DebateRoomSessionRepository sessionRepository;
    private final DebateScheduleIndex scheduleIndex;
    private final DebateStageDeadlineSynchronizer stageDeadlineSynchronizer;
    private final DebateMediaReconcileSynchronizer mediaReconcileSynchronizer;
    private final DebateTranscriptRepository transcriptRepository;
    private final DebateStateMachine stateMachine;
    private final DebateRoomStatePublisher statePublisher;
    private final DebateControlExecutor controlExecutor;
    private final DebateRoomLockRegistry roomLockRegistry;
    private final DebateRoomAccessService roomAccessService;
    private final PlatformTransactionManager transactionManager;
    private final ConcurrentMap<Long, RetryBackoff> retryBackoffs = new ConcurrentHashMap<>();
    private final RecorderTransitionDispatcher recorderDispatcher;
    private final RecorderProperties recorderProperties;

    public void advanceExpiredStages() {
        advanceExpiredStages(DEFAULT_EXPIRED_STAGE_BATCH_SIZE);
    }

    public void advanceExpiredStages(int batchSize) {
        if (batchSize <= 0) {
            throw new IllegalArgumentException("batch size must be greater than zero");
        }
        Instant now = Instant.now();
        List<Long> dueRoomIds;
        try {
            dueRoomIds = scheduleIndex.findDueStages(now.toEpochMilli(), batchSize);
        } catch (RuntimeException exception) {
            log.error("자동 토론 단계 전환 대상 조회에 실패했습니다.", exception);
            return;
        }

        for (Long debateRoomId : dueRoomIds) {
            if (debateRoomId != null) {
                processDueStage(debateRoomId, now);
            }
        }
    }

    private void processDueStage(Long debateRoomId, Instant now) {
        roomLockRegistry.withLock(debateRoomId, () -> {
            try {
                DebateRoomSession session = sessionRepository.findById(debateRoomId).orElse(null);
                if (session == null) {
                    retryBackoffs.remove(debateRoomId);
                    stageDeadlineSynchronizer.remove(debateRoomId);
                    return;
                }
                if (!hasActiveDeadline(session)) {
                    retryBackoffs.remove(debateRoomId);
                    stageDeadlineSynchronizer.synchronize(session);
                    return;
                }

                long stageEndsAt = session.getStageEndsAtEpochMillis();
                if (stageEndsAt > now.toEpochMilli()) {
                    retryBackoffs.remove(debateRoomId);
                    stageDeadlineSynchronizer.synchronize(session);
                    return;
                }

                RetryBackoff retryBackoff = retryBackoffs.get(debateRoomId);
                if (retryBackoff != null && now.isBefore(retryBackoff.retryAt())) {
                    stageDeadlineSynchronizer.scheduleAt(
                        debateRoomId, retryBackoff.retryAt().toEpochMilli());
                    return;
                }
                advance(session, now, false);
            } catch (RuntimeException exception) {
                scheduleRetry(debateRoomId, now);
                log.error("자동 토론 단계 전환에 실패했습니다. roomId={}", debateRoomId, exception);
            }
        });
    }

    public WaitingRoomStateRes advanceByCurrentSpeaker(Long debateRoomId) {
        Long requesterUserId = currentUserIdProvider.currentUserId();
        return roomLockRegistry.withLock(debateRoomId, () -> {
            if (!roomAccessService.canAccess(debateRoomId, requesterUserId)) {
                throw new BusinessException(ErrorCode.FORBIDDEN);
            }
            DebateRoomSession session = findSession(debateRoomId);
            validateManualAdvance(session, requesterUserId);

            Instant now = Instant.now();
            DebateRoomSession previous = copyOf(session);
            DebateStateMachine.Transition transition = stateMachine.advanceManually(session, now);
            return applyTransition(session, previous, transition, now, true);
        });
    }

    private void advance(DebateRoomSession session, Instant now, boolean throwOnControlFailure) {
        DebateRoomSession previous = copyOf(session);
        DebateStateMachine.Transition transition = stateMachine.advance(session, now);
        if (!transition.changed()) {
            scheduleRetry(session.getDebateRoomId(), now);
            log.warn("만료된 토론 단계가 변경되지 않았습니다. roomId={}", session.getDebateRoomId());
            return;
        }
        applyTransition(session, previous, transition, now, throwOnControlFailure);
    }

    private WaitingRoomStateRes applyTransition(
        DebateRoomSession session,
        DebateRoomSession previous,
        DebateStateMachine.Transition transition,
        Instant now,
        boolean throwOnControlFailure) {
        if (!transition.changed()) {
            return WaitingRoomStateRes.of(session);
        }

        if (!controlExecutor.apply(session, previous)) {
            compensateMedia(previous, session);
            if (throwOnControlFailure) {
                throw new BusinessException(ErrorCode.DEBATE_MEDIA_CONTROL_FAILED);
            }
            scheduleRetry(session.getDebateRoomId(), now);
            return WaitingRoomStateRes.of(previous);
        }
        retryBackoffs.remove(session.getDebateRoomId());

        try {
            new TransactionTemplate(transactionManager)
                .executeWithoutResult(
                    transactionStatus ->
                        persistRelationalTransition(session, previous, transition, now));
            session.advanceStateVersion();
            sessionRepository.save(session);
            stageDeadlineSynchronizer.synchronize(session);
            if (DebateRoomSession.STATUS_FINISHED.equals(session.getStatus())) {
                mediaReconcileSynchronizer.remove(session.getDebateRoomId());
            }
        } catch (RuntimeException exception) {
            compensateMedia(previous, session);
            if (!throwOnControlFailure) {
                scheduleRetry(session.getDebateRoomId(), now);
                return WaitingRoomStateRes.of(previous);
            }
            throw exception;
        }

        boolean delivered = recorderDispatcher.dispatch(
            session.getDebateRoomId(),
            session.getRecorderSessionId(),
            session.getStateVersion(),
            now,
            activeRecorderTurns(session),
            transition.eventType() == DebateRoomStateEventType.DEBATE_FINISHED);
        if (!delivered) {
            log.warn("Recorder transition delivery exhausted. roomId={}, stateVersion={}",
                session.getDebateRoomId(), session.getStateVersion());
        }

        WaitingRoomStateRes state = WaitingRoomStateRes.of(session);
        statePublisher.publish(transition.eventType(), state);
        return state;
    }

    private List<RecorderClient.Turn> activeRecorderTurns(DebateRoomSession session) {
        if (!DebateRoomSession.STATUS_IN_PROGRESS.equals(session.getStatus())
            || session.getCurrentStageOrder() == null) {
            return List.of();
        }
        return transcriptRepository.findRecorderProjectionByDebateRoomId(session.getDebateRoomId()).stream()
            .filter(t -> t.getUserId() != null && t.getStageOrder() != null
                && java.util.Objects.equals(t.getStageOrder(), session.getCurrentStageOrder())
                && session.getCurrentSpeakerIds().contains(t.getUserId()))
            .map(t -> new RecorderClient.Turn(t.getTranscriptId(), t.getUserId(),
                "user-" + t.getUserId(), t.getStageOrder(), t.getRecordingId(),
                t.getTeam(), t.getRole()))
            .toList();
    }

    private void persistRelationalTransition(
        DebateRoomSession session,
        DebateRoomSession previous,
        DebateStateMachine.Transition transition,
        Instant now) {
        closeCurrentStageTranscript(previous, now);
        startCurrentStageTranscript(session, now);
        finalizeRoomIfFinished(session, transition.eventType(), now);
    }

    private void compensateMedia(DebateRoomSession previous, DebateRoomSession attempted) {
        try {
            if (!controlExecutor.compensate(previous, attempted)) {
                log.error(
                    "토론 단계 전환 실패 후 LiveKit 상태 원복에 실패했습니다. roomId={}",
                    previous.getDebateRoomId());
            }
        } catch (RuntimeException compensationFailure) {
            log.error(
                "토론 단계 전환 실패 후 LiveKit 상태 원복 중 예외가 발생했습니다. roomId={}",
                previous.getDebateRoomId(),
                compensationFailure);
        }
    }

    private void finalizeRoomIfFinished(
        DebateRoomSession session, DebateRoomStateEventType eventType, Instant endedAt) {
        if (eventType != DebateRoomStateEventType.DEBATE_FINISHED) {
            return;
        }

        DebateRoom room = roomRepository.findById(session.getDebateRoomId())
            .orElseThrow(() -> new BusinessException(ErrorCode.DEBATE_ROOM_NOT_FOUND));
        room.finish(LocalDateTime.ofInstant(endedAt, java.time.ZoneId.systemDefault()));
        roomRepository.save(room);
    }

    private void closeCurrentStageTranscript(DebateRoomSession previous, Instant endedAt) {
        if (!DebateRoomSession.STATUS_IN_PROGRESS.equals(previous.getStatus())
            || previous.getCurrentStageOrder() == null) {
            return;
        }

        LocalDateTime actualEndedAt = LocalDateTime.ofInstant(endedAt, java.time.ZoneId.systemDefault());
        List<DebateTranscript> transcripts = transcriptRepository
            .findAllByDebateRoomIdAndStageOrderAndUserIdIn(
                previous.getDebateRoomId(),
                previous.getCurrentStageOrder(),
                previous.getCurrentSpeakerIds());
        transcripts.forEach(transcript ->
            transcript.updateEndedAt(
                actualEndedAt,
                actualEndedAt.plusSeconds(recorderProperties.resultTimeoutSeconds())));
        transcriptRepository.saveAll(transcripts);
    }

    private void startCurrentStageTranscript(DebateRoomSession session, Instant startedAt) {
        if (!DebateRoomSession.STATUS_IN_PROGRESS.equals(session.getStatus())
            || session.getCurrentStageOrder() == null) {
            return;
        }

        int stageOrder = session.getCurrentStageOrder();
        long stageSeconds = session.getSteps().stream()
            .filter(step -> step.getOrder() == stageOrder)
            .mapToLong(DebateRoomSession.Step::getSeconds)
            .max()
            .orElseThrow(() -> new BusinessException(ErrorCode.DEBATE_SLOT_NOT_FOUND));
        LocalDateTime actualSpokenAt =
            LocalDateTime.ofInstant(startedAt, java.time.ZoneId.systemDefault());
        LocalDateTime expectedEndedAt = actualSpokenAt.plusSeconds(stageSeconds);
        List<DebateTranscript> transcripts = transcriptRepository
            .findAllByDebateRoomIdAndStageOrderAndUserIdIn(
                session.getDebateRoomId(), stageOrder, session.getCurrentSpeakerIds());
        transcripts.forEach(
            transcript -> {
              transcript.updateTiming(actualSpokenAt, expectedEndedAt);
              transcript.markRecording();
            });
        transcriptRepository.saveAll(transcripts);
    }

    private void validateManualAdvance(DebateRoomSession session, Long requesterUserId) {
        if (!DebateRoomSession.STATUS_IN_PROGRESS.equals(session.getStatus())
            || session.isPaused()) {
            throw new BusinessException(ErrorCode.DEBATE_NOT_IN_PROGRESS);
        }
        if (!session.getCurrentSpeakerIds().contains(requesterUserId)) {
            throw new BusinessException(ErrorCode.DEBATE_NOT_CURRENT_SPEAKER);
        }
        if (session.getCurrentSpeakerIds().size() != 1) {
            throw new BusinessException(ErrorCode.DEBATE_EARLY_ADVANCE_NOT_ALLOWED);
        }
    }

    private DebateRoomSession findSession(Long debateRoomId) {
        return sessionRepository.findById(debateRoomId)
            .orElseThrow(() -> new BusinessException(ErrorCode.DEBATE_ROOM_SESSION_NOT_FOUND));
    }

    private boolean hasActiveDeadline(DebateRoomSession session) {
        return !session.isPaused()
            && session.getStageEndsAtEpochMillis() != null
            && (DebateRoomSession.STATUS_PREPARING.equals(session.getStatus())
                || DebateRoomSession.STATUS_IN_PROGRESS.equals(session.getStatus()));
    }

    private void scheduleRetry(Long debateRoomId, Instant now) {
        RetryBackoff retryBackoff = retryBackoffs.compute(
            debateRoomId,
            (ignored, previous) -> {
                int failures = previous == null ? 1 : previous.failureCount() + 1;
                long delayMillis = Math.min(5_000L, 500L << Math.min(failures - 1, 3));
                return new RetryBackoff(failures, now.plusMillis(delayMillis));
            });
        stageDeadlineSynchronizer.scheduleAt(
            debateRoomId, retryBackoff.retryAt().toEpochMilli());
    }

    private DebateRoomSession copyOf(DebateRoomSession session) {
        return DebateRoomSession.builder()
            .debateRoomId(session.getDebateRoomId())
            .hostUserId(session.getHostUserId())
            .teacherUserId(session.getTeacherUserId())
            .roomName(session.getRoomName())
            .debateTopic(session.getDebateTopic())
            .debateType(session.getDebateType())
            .participantCount(session.getParticipantCount())
            .prepBetweenEnabled(session.isPrepBetweenEnabled())
            .prepBetweenSeconds(session.getPrepBetweenSeconds())
            .prepFinalEnabled(session.isPrepFinalEnabled())
            .prepFinalSeconds(session.getPrepFinalSeconds())
            .status(session.getStatus())
            .paused(session.isPaused())
            .pausedAtEpochMillis(session.getPausedAtEpochMillis())
            .stateVersion(session.getStateVersion())
            .recorderSessionId(session.getRecorderSessionId())
            .currentStageOrder(session.getCurrentStageOrder())
            .currentSpeakerIds(new ArrayList<>(session.getCurrentSpeakerIds()))
            .remainingStageTimeSeconds(session.getRemainingStageTimeSeconds())
            .stageElapsedSeconds(session.getStageElapsedSeconds())
            .stageEndsAtEpochMillis(session.getStageEndsAtEpochMillis())
            .mediaOverrides((session.getMediaOverrides() == null ? java.util.Map.<Long, DebateRoomSession.MediaOverride>of() : session.getMediaOverrides()).entrySet().stream()
                .collect(java.util.stream.Collectors.toMap(
                    java.util.Map.Entry::getKey,
                    entry -> DebateRoomSession.MediaOverride.builder()
                        .audioEnabled(entry.getValue().getAudioEnabled())
                        .videoEnabled(entry.getValue().getVideoEnabled())
                        .build(),
                    (left, right) -> left,
                    java.util.LinkedHashMap::new)))
            .steps(session.getSteps().stream().map(this::copyStep).toList())
            .roleAssignments(session.getRoleAssignments().stream().map(this::copyAssignment).toList())
            .members(session.getMembers().stream().map(this::copyMember).toList())
            .build();
    }

    private DebateRoomSession.Step copyStep(DebateRoomSession.Step step) {
        return DebateRoomSession.Step.builder()
            .order(step.getOrder())
            .side(step.getSide())
            .label(step.getLabel())
            .seconds(step.getSeconds())
            .build();
    }

    private DebateRoomSession.RoleAssignment copyAssignment(
        DebateRoomSession.RoleAssignment assignment) {
        return DebateRoomSession.RoleAssignment.builder()
            .stepOrder(assignment.getStepOrder())
            .side(assignment.getSide())
            .roleLabel(assignment.getRoleLabel())
            .userId(assignment.getUserId())
            .build();
    }

    private DebateRoomSession.Member copyMember(DebateRoomSession.Member member) {
        return DebateRoomSession.Member.builder()
            .userId(member.getUserId())
            .userName(member.getUserName())
            .profileImageId(member.getProfileImageId())
            .role(member.getRole())
            .team(member.getTeam())
            .ready(member.isReady())
            .build();
    }

    private record RetryBackoff(int failureCount, Instant retryAt) {}
}
