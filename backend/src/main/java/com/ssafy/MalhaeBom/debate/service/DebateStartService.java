package com.ssafy.MalhaeBom.debate.service;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.debate.domain.DebateRoom;
import com.ssafy.MalhaeBom.debate.domain.DebateRoomRole;
import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.domain.DebateRoleDefinition;
import com.ssafy.MalhaeBom.debate.domain.DebateTranscript;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRoleRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomSessionRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateRoleDefinitionRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateTranscriptRepository;
import com.ssafy.MalhaeBom.debate.dto.response.DebateRoomStateEventType;
import com.ssafy.MalhaeBom.debate.dto.response.WaitingRoomStateRes;
import com.ssafy.MalhaeBom.livekit.exception.LiveKitControlException;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import com.ssafy.MalhaeBom.recording.RecorderSessionService;
import com.ssafy.MalhaeBom.recording.RecorderProperties;
import com.ssafy.MalhaeBom.debate.repository.DebateTranscriptRepository.RecorderTranscriptProjection;

@Service
@RequiredArgsConstructor
@Slf4j
public class DebateStartService {

    private static final int INITIAL_PREPARATION_SECONDS = 5;

    private final CurrentUserIdProvider currentUserIdProvider;
    private final UserRepository userRepository;
    private final DebateRoomRepository debateRoomRepository;
    private final DebateRoomSessionRepository debateRoomSessionRepository;
    private final DebateStageDeadlineSynchronizer stageDeadlineSynchronizer;
    private final DebateRoleDefinitionRepository debateRoleDefinitionRepository;
    private final DebateRoomRoleRepository debateRoomRoleRepository;
    private final DebateTranscriptRepository debateTranscriptRepository;
    private final DebateStateMachine debateStateMachine;
    private final DebateRoomStatePublisher statePublisher;
    private final DebateControlExecutor controlExecutor;
    private final DebateRoomLockRegistry roomLockRegistry;
    private final DebateRoomAccessService roomAccessService;
    private final PlatformTransactionManager transactionManager;
    private final RecorderSessionService recorderSessionService;
    private final RecorderProperties recorderProperties;

    public WaitingRoomStateRes start(Long debateRoomId) {
        return roomLockRegistry.withLock(debateRoomId, () -> startLocked(debateRoomId));
    }

    private WaitingRoomStateRes startLocked(Long debateRoomId) {
        User currentUser = getCurrentUser();
        DebateRoom room = findRoom(debateRoomId);
        DebateRoomSession session = findSession(debateRoomId);
        if (!roomAccessService.canAccess(debateRoomId, currentUser.getId())) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        // Validate all user/state preconditions before touching recorder or relational state.
        session.validateStart(currentUser.getId());
        DebateRoomSession previous = sessionBeforeStart(session);

        String debateType = session.getDebateType() == null
            ? room.getDebateType()
            : session.getDebateType();

        List<DebateRoomSession.Step> steps = session.getSteps().stream()
            .sorted(Comparator.comparingInt(DebateRoomSession.Step::getOrder))
            .toList();
        if (steps.isEmpty()) {
            throw new BusinessException(ErrorCode.DEBATE_START_NOT_READY);
        }

        validateRecorderConfiguration(room, debateType, steps, session);
        validateRetrySnapshot(debateRoomId);

        String recorderSessionId = session.getRecorderSessionId() == null
            ? "room-" + debateRoomId + "-" + UUID.randomUUID()
            : session.getRecorderSessionId();
        boolean recorderPrepared = false;
        recorderSessionService.prepare(
            debateRoomId,
            recorderSessionId,
            session.getRoleAssignments().stream()
                .map(DebateRoomSession.RoleAssignment::getUserId)
                .filter(java.util.Objects::nonNull)
                .toList());
        session.armRecorderSession(recorderSessionId);
        recorderPrepared = true;

        Map<Integer, DebateRoomSession.Step> firstStepByOrder = steps.stream()
            .collect(Collectors.toMap(
                DebateRoomSession.Step::getOrder,
                Function.identity(),
                (left, right) -> left));

        Instant now = Instant.now();
        LocalDateTime transcriptBaseTime = LocalDateTime.now();
        Map<Integer, LocalDateTime> stageStartTimes = stageStartTimes(steps, transcriptBaseTime, session);

        int firstStageOrder = steps.get(0).getOrder();
        try {
            new TransactionTemplate(transactionManager)
                .executeWithoutResult(
                    transactionStatus -> createStartRecords(
                        debateRoomId, debateType, session, steps, firstStepByOrder, stageStartTimes,
                        recorderSessionId));
            List<com.ssafy.MalhaeBom.recording.RecorderClient.Turn> turns = recorderManifest(
                debateRoomId, recorderSessionId);
            recorderSessionService.activate(debateRoomId, recorderSessionId,
                room.getDebateTopic(), debateType,
                session.getStateVersion(), session.getStateVersion() + 1, turns);
            session.start(currentUser.getId());
            session.armRecorderSession(recorderSessionId);
            session.beginPreparing(
                firstStageOrder,
                debateStateMachine.speakerIds(session, firstStageOrder),
                INITIAL_PREPARATION_SECONDS,
                now.toEpochMilli());
            controlExecutor.applyOrThrow(session, previous);
            session.advanceStateVersion();
            persistSession(session);
            stageDeadlineSynchronizer.synchronize(session);
        } catch (LiveKitControlException exception) {
            compensateMedia(previous, session);
            cancelRecorder(debateRoomId, recorderSessionId, recorderPrepared, "START_FAILED");
            throw new BusinessException(ErrorCode.DEBATE_MEDIA_CONTROL_FAILED);
        } catch (RuntimeException exception) {
            compensateMedia(previous, session);
            cancelRecorder(debateRoomId, recorderSessionId, recorderPrepared, "START_FAILED");
            throw exception;
        }

        WaitingRoomStateRes state = WaitingRoomStateRes.of(session);
        try {
            statePublisher.publish(DebateRoomStateEventType.DEBATE_PREPARING, state);
            return state;
        } catch (RuntimeException publishFailure) {
            // Redis, media policy, and recorder activation are already committed.
            // Keep the recorder alive so a transient STOMP failure cannot leave
            // a running debate without audio capture.
            log.error("Debate start state publish failed after commit. roomId={}", debateRoomId,
                publishFailure);
            throw publishFailure;
        }
    }

    private List<com.ssafy.MalhaeBom.recording.RecorderClient.Turn> recorderManifest(
        Long debateRoomId, String recorderSessionId) {
        return new TransactionTemplate(transactionManager).execute(status -> {
            List<RecorderTranscriptProjection> projections =
                debateTranscriptRepository.findRecorderProjectionByDebateRoomId(debateRoomId);
            for (RecorderTranscriptProjection projection : projections) {
                if (projection.getTranscriptId() == null) continue;
                String expectedRecordingId = RecorderSessionService.recordingId(
                    recorderSessionId, projection.getTranscriptId());
                boolean unused = projection.getStatus() == null
                    || projection.getStatus()
                        == com.ssafy.MalhaeBom.debate.domain.DebateTranscriptStatus.PENDING;
                if (unused && !expectedRecordingId.equals(projection.getRecordingId())) {
                    debateTranscriptRepository.findById(projection.getTranscriptId()).ifPresent(t ->
                        t.assignRecording(expectedRecordingId));
                }
            }
            List<RecorderTranscriptProjection> refreshed =
                debateTranscriptRepository.findRecorderProjectionByDebateRoomId(debateRoomId);
            boolean invalid = refreshed.stream().anyMatch(p ->
                p.getTranscriptId() == null || p.getTranscriptId() <= 0
                    || p.getUserId() == null || p.getUserId() <= 0
                    || p.getStageOrder() == null || p.getStageOrder() <= 0
                    || p.getRecordingId() == null || p.getRecordingId().isBlank()
                    || !("pro".equals(p.getTeam()) || "con".equals(p.getTeam()))
                    || p.getRole() == null || p.getRole().isBlank()
                    || p.getRole().length() > 50);
            if (invalid) {
                throw new BusinessException(ErrorCode.DEBATE_RECORDER_MANIFEST_INVALID);
            }
            return refreshed.stream()
                .map(p -> new com.ssafy.MalhaeBom.recording.RecorderClient.Turn(
                    p.getTranscriptId(), p.getUserId(), "user-" + p.getUserId(),
                    p.getStageOrder(), p.getRecordingId(), p.getTeam(), p.getRole()))
                .toList();
        });
    }

    private void cancelRecorder(Long debateRoomId, String sessionId, boolean prepared, String reason) {
        if (!prepared) return;
        try {
            recorderSessionService.cancel(debateRoomId, sessionId, reason);
        } catch (RuntimeException cancelFailure) {
            log.warn("Recorder cancellation failed. roomId={}, sessionId={}", debateRoomId, sessionId,
                cancelFailure);
        }
    }

    private List<DebateTranscript> createStartRecords(
        Long debateRoomId,
        String debateType,
        DebateRoomSession session,
        List<DebateRoomSession.Step> steps,
        Map<Integer, DebateRoomSession.Step> firstStepByOrder,
        Map<Integer, LocalDateTime> stageStartTimes,
        String recorderSessionId) {
        List<DebateTranscript> created = new java.util.ArrayList<>();
        if (debateRoomRoleRepository.existsByDebateRoomId(debateRoomId)) {
            resetPendingStartRecords(debateRoomId);
        }
        for (DebateRoomSession.RoleAssignment assignment : session.getRoleAssignments()) {
            DebateRoomSession.Step step = firstStepByOrder.get(assignment.getStepOrder());
            if (step == null) {
                throw new BusinessException(ErrorCode.DEBATE_SLOT_NOT_FOUND);
            }

            DebateRoleDefinition definition =
                debateRoleDefinitionRepository.save(
                    DebateRoleDefinition.create(
                        debateType,
                        assignment.getSide(),
                        assignment.getRoleLabel(),
                        assignment.getStepOrder(),
                        Math.toIntExact(step.getSeconds())));

            DebateRoomRole roomRole =
                debateRoomRoleRepository.save(
                    DebateRoomRole.create(
                        debateRoomId, assignment.getUserId(), definition.getId()));

            if (assignment.getUserId() != null) {
                LocalDateTime spokenAt = stageStartTimes.get(assignment.getStepOrder());
                LocalDateTime endedAt =
                    spokenAt.plusSeconds(stageSeconds(steps, assignment.getStepOrder()));
                DebateTranscript transcript = debateTranscriptRepository.save(
                    DebateTranscript.create(roomRole.getId(), spokenAt, endedAt));
                if (transcript != null && transcript.getId() != null) {
                    transcript.assignRecording(
                        com.ssafy.MalhaeBom.recording.RecorderSessionService.recordingId(
                            recorderSessionId, transcript.getId()),
                        endedAt.plusSeconds(recorderProperties.resultTimeoutSeconds()));
                }
                if (transcript != null) created.add(transcript);
            }
        }
        return created;
    }

    private void resetPendingStartRecords(Long debateRoomId) {
        List<DebateRoomRole> existingRoles =
            debateRoomRoleRepository.findAllByDebateRoomId(debateRoomId);
        if (existingRoles.isEmpty()) {
            throw new BusinessException(ErrorCode.DEBATE_START_SNAPSHOT_CONFLICT);
        }
        List<Long> roleIds = existingRoles.stream()
            .map(DebateRoomRole::getId)
            .filter(java.util.Objects::nonNull)
            .toList();
        List<DebateTranscript> existingTranscripts = roleIds.isEmpty()
            ? List.of()
            : debateTranscriptRepository.findAllByDebateRoomRoleIdIn(roleIds);
        boolean resettable = existingTranscripts.stream().allMatch(transcript ->
            transcript.getStatus() == null
                || transcript.getStatus() == com.ssafy.MalhaeBom.debate.domain.DebateTranscriptStatus.PENDING);
        if (!resettable) {
            throw new BusinessException(ErrorCode.DEBATE_START_SNAPSHOT_CONFLICT);
        }
        debateTranscriptRepository.deleteAllInBatch(existingTranscripts);
        debateRoomRoleRepository.deleteAllInBatch(existingRoles);
        List<Long> definitionIds = existingRoles.stream()
            .map(DebateRoomRole::getDebateRoleDefinitionId)
            .filter(java.util.Objects::nonNull)
            .toList();
        if (!definitionIds.isEmpty()) {
            debateRoleDefinitionRepository.deleteAllByIdInBatch(definitionIds);
        }
    }

    private void validateRetrySnapshot(Long debateRoomId) {
        if (!debateRoomRoleRepository.existsByDebateRoomId(debateRoomId)) {
            return;
        }
        List<DebateRoomRole> existingRoles =
            debateRoomRoleRepository.findAllByDebateRoomId(debateRoomId);
        if (existingRoles.isEmpty()) {
            throw new BusinessException(ErrorCode.DEBATE_START_SNAPSHOT_CONFLICT);
        }
        List<Long> roleIds = existingRoles.stream()
            .map(DebateRoomRole::getId)
            .filter(java.util.Objects::nonNull)
            .toList();
        List<DebateTranscript> transcripts = roleIds.isEmpty()
            ? List.of()
            : debateTranscriptRepository.findAllByDebateRoomRoleIdIn(roleIds);
        if (transcripts.stream().anyMatch(transcript ->
            transcript.getStatus() != null
                && transcript.getStatus() != com.ssafy.MalhaeBom.debate.domain.DebateTranscriptStatus.PENDING)) {
            throw new BusinessException(ErrorCode.DEBATE_START_SNAPSHOT_CONFLICT);
        }
    }

    private void validateRecorderConfiguration(
        DebateRoom room,
        String debateType,
        List<DebateRoomSession.Step> steps,
        DebateRoomSession session) {
        if (room.getDebateTopic() == null || room.getDebateTopic().isBlank()
            || room.getDebateTopic().length() > 500
            || debateType == null || debateType.isBlank() || debateType.length() > 30) {
            throw new BusinessException(ErrorCode.DEBATE_RECORDER_MANIFEST_INVALID);
        }
        boolean invalidStep = steps.stream().anyMatch(step ->
            step.getOrder() <= 0
                || step.getSeconds() <= 0
                || step.getSeconds() > Integer.MAX_VALUE
                || step.getSide() == null
                || !("pro".equals(step.getSide()) || "con".equals(step.getSide()))
                || step.getLabel() == null
                || step.getLabel().isBlank()
                || step.getLabel().length() > 50);
        java.util.Set<Integer> stepOrders = steps.stream()
            .map(DebateRoomSession.Step::getOrder)
            .collect(Collectors.toSet());
        boolean invalidAssignment = session.getRoleAssignments().stream().anyMatch(assignment ->
            assignment.getStepOrder() <= 0
                || !stepOrders.contains(assignment.getStepOrder())
                || assignment.getSide() == null
                || !("pro".equals(assignment.getSide()) || "con".equals(assignment.getSide()))
                || assignment.getRoleLabel() == null
                || assignment.getRoleLabel().isBlank()
                || assignment.getRoleLabel().length() > 50);
        if (invalidStep || invalidAssignment) {
            throw new BusinessException(ErrorCode.DEBATE_RECORDER_MANIFEST_INVALID);
        }
    }

    private void compensateMedia(DebateRoomSession previous, DebateRoomSession attempted) {
        try {
            if (!controlExecutor.compensate(previous, attempted)) {
                log.error(
                    "토론 시작 실패 후 LiveKit 상태 원복에 실패했습니다. roomId={}",
                    previous.getDebateRoomId());
            }
        } catch (RuntimeException compensationFailure) {
            log.error(
                "토론 시작 실패 후 LiveKit 상태 원복 중 예외가 발생했습니다. roomId={}",
                previous.getDebateRoomId(),
                compensationFailure);
        }
    }

    static Map<Integer, LocalDateTime> stageStartTimes(
        List<DebateRoomSession.Step> steps,
        LocalDateTime baseTime,
        DebateRoomSession session) {
        Map<Integer, LocalDateTime> result = new java.util.LinkedHashMap<>();
        LocalDateTime nextStart = baseTime.plusSeconds(INITIAL_PREPARATION_SECONDS);

        List<Integer> stageOrders = steps.stream()
            .map(DebateRoomSession.Step::getOrder)
            .distinct()
            .toList();

        for (int index = 0; index < stageOrders.size(); index++) {
            Integer stageOrder = stageOrders.get(index);
            result.put(stageOrder, nextStart);
            nextStart = nextStart.plusSeconds(stageSeconds(steps, stageOrder));
            if (index + 1 < stageOrders.size()) {
                nextStart = nextStart.plusSeconds(
                    preparationSecondsBefore(session, stageOrders.get(index + 1), stageOrders));
            }
        }
        return result;
    }

    private static int preparationSecondsBefore(
        DebateRoomSession session, int nextStageOrder, List<Integer> stageOrders) {
        boolean isFinalStage = stageOrders.get(stageOrders.size() - 1) == nextStageOrder;
        if (isFinalStage && session.isPrepFinalEnabled()) {
            return Math.toIntExact(session.getPrepFinalSeconds());
        }
        return session.isPrepBetweenEnabled()
            ? Math.toIntExact(session.getPrepBetweenSeconds())
            : 0;
    }

    private static int stageSeconds(List<DebateRoomSession.Step> steps, int stageOrder) {
        return Math.toIntExact(steps.stream()
            .filter(step -> step.getOrder() == stageOrder)
            .mapToLong(DebateRoomSession.Step::getSeconds)
            .max()
            .orElseThrow(() -> new BusinessException(ErrorCode.DEBATE_SLOT_NOT_FOUND)));
    }

    private void persistSession(DebateRoomSession session) {
        debateRoomSessionRepository.save(session);
    }

    private DebateRoomSession sessionBeforeStart(DebateRoomSession session) {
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
            .status(DebateRoomSession.STATUS_WAITING)
            .paused(false)
            .pausedAtEpochMillis(null)
            .stateVersion(session.getStateVersion())
            .recorderSessionId(session.getRecorderSessionId())
            .currentStageOrder(null)
            .currentSpeakerIds(new java.util.ArrayList<>())
            .remainingStageTimeSeconds(null)
            .stageElapsedSeconds(null)
            .stageEndsAtEpochMillis(null)
            .mediaOverrides(new java.util.LinkedHashMap<>(session.getMediaOverrides() == null
                ? java.util.Map.of()
                : session.getMediaOverrides()))
            .steps(session.getSteps())
            .roleAssignments(session.getRoleAssignments())
            .members(session.getMembers())
            .build();
    }

    private DebateRoom findRoom(Long debateRoomId) {
        return debateRoomRepository.findById(debateRoomId)
            .orElseThrow(() -> new BusinessException(ErrorCode.DEBATE_ROOM_NOT_FOUND));
    }

    private DebateRoomSession findSession(Long debateRoomId) {
        return debateRoomSessionRepository.findById(debateRoomId)
            .orElseThrow(() -> new BusinessException(ErrorCode.DEBATE_ROOM_SESSION_NOT_FOUND));
    }

    private User getCurrentUser() {
        Long currentUserId = currentUserIdProvider.currentUserId();
        User user = userRepository.findById(currentUserId)
            .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
        if (user.isWithdrawn()) {
            throw new BusinessException(ErrorCode.ACCOUNT_WITHDRAWN);
        }
        return user;
    }
}
