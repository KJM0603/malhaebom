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
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@RequiredArgsConstructor
@Slf4j
public class DebateStartService {

    private static final int INITIAL_PREPARATION_SECONDS = 5;

    private final CurrentUserIdProvider currentUserIdProvider;
    private final UserRepository userRepository;
    private final DebateRoomRepository debateRoomRepository;
    private final DebateRoomSessionRepository debateRoomSessionRepository;
    private final DebateRoleDefinitionRepository debateRoleDefinitionRepository;
    private final DebateRoomRoleRepository debateRoomRoleRepository;
    private final DebateTranscriptRepository debateTranscriptRepository;
    private final DebateStateMachine debateStateMachine;
    private final DebateRoomStatePublisher statePublisher;
    private final DebateControlExecutor controlExecutor;
    private final DebateRoomLockRegistry roomLockRegistry;
    private final DebateRoomAccessService roomAccessService;
    private final PlatformTransactionManager transactionManager;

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
        DebateRoomSession previous = sessionBeforeStart(session);

        session.start(currentUser.getId());
        String debateType = session.getDebateType() == null
            ? room.getDebateType()
            : session.getDebateType();

        List<DebateRoomSession.Step> steps = session.getSteps().stream()
            .sorted(Comparator.comparingInt(DebateRoomSession.Step::getOrder))
            .toList();
        if (steps.isEmpty()) {
            throw new BusinessException(ErrorCode.DEBATE_START_NOT_READY);
        }

        Map<Integer, DebateRoomSession.Step> firstStepByOrder = steps.stream()
            .collect(Collectors.toMap(
                DebateRoomSession.Step::getOrder,
                Function.identity(),
                (left, right) -> left));

        Instant now = Instant.now();
        LocalDateTime transcriptBaseTime = LocalDateTime.now();
        Map<Integer, LocalDateTime> stageStartTimes = stageStartTimes(steps, transcriptBaseTime, session);

        int firstStageOrder = steps.get(0).getOrder();
        session.beginPreparing(
            firstStageOrder,
            debateStateMachine.speakerIds(session, firstStageOrder),
            INITIAL_PREPARATION_SECONDS,
            now.toEpochMilli());
        try {
            controlExecutor.applyOrThrow(session, previous);
            new TransactionTemplate(transactionManager)
                .executeWithoutResult(
                    transactionStatus ->
                        createStartRecords(
                            debateRoomId,
                            debateType,
                            session,
                            steps,
                            firstStepByOrder,
                            stageStartTimes));
            session.advanceStateVersion();
            persistSession(session);
        } catch (LiveKitControlException exception) {
            compensateMedia(previous, session);
            throw new BusinessException(ErrorCode.DEBATE_MEDIA_CONTROL_FAILED);
        } catch (RuntimeException exception) {
            compensateMedia(previous, session);
            throw exception;
        }

        WaitingRoomStateRes state = WaitingRoomStateRes.of(session);
        statePublisher.publish(DebateRoomStateEventType.DEBATE_PREPARING, state);
        return state;
    }

    private void createStartRecords(
        Long debateRoomId,
        String debateType,
        DebateRoomSession session,
        List<DebateRoomSession.Step> steps,
        Map<Integer, DebateRoomSession.Step> firstStepByOrder,
        Map<Integer, LocalDateTime> stageStartTimes) {
        if (debateRoomRoleRepository.existsByDebateRoomId(debateRoomId)) {
            return;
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
                debateTranscriptRepository.save(
                    DebateTranscript.create(roomRole.getId(), spokenAt, endedAt));
            }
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
            .debateType(session.getDebateType())
            .participantCount(session.getParticipantCount())
            .prepBetweenEnabled(session.isPrepBetweenEnabled())
            .prepBetweenSeconds(session.getPrepBetweenSeconds())
            .prepFinalEnabled(session.isPrepFinalEnabled())
            .prepFinalSeconds(session.getPrepFinalSeconds())
            .status(DebateRoomSession.STATUS_WAITING)
            .stateVersion(session.getStateVersion())
            .currentStageOrder(null)
            .currentSpeakerIds(new java.util.ArrayList<>())
            .remainingStageTimeSeconds(null)
            .stageElapsedSeconds(null)
            .stageEndsAtEpochMillis(null)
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
