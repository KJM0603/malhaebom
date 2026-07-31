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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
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

    @Transactional
    public WaitingRoomStateRes start(Long debateRoomId) {
        User currentUser = getCurrentUser();
        DebateRoom room = findRoom(debateRoomId);
        DebateRoomSession session = findSession(debateRoomId);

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

        for (DebateRoomSession.RoleAssignment assignment : session.getRoleAssignments()) {
            DebateRoomSession.Step step = firstStepByOrder.get(assignment.getStepOrder());
            if (step == null) {
                throw new BusinessException(ErrorCode.DEBATE_SLOT_NOT_FOUND);
            }

            DebateRoleDefinition definition = debateRoleDefinitionRepository.save(
                DebateRoleDefinition.create(
                    debateType,
                    assignment.getSide(),
                    assignment.getRoleLabel(),
                    assignment.getStepOrder(),
                    Math.toIntExact(step.getSeconds())));

            DebateRoomRole roomRole = debateRoomRoleRepository.save(
                DebateRoomRole.create(
                    debateRoomId,
                    assignment.getUserId(),
                    definition.getId()));

            if (assignment.getUserId() != null) {
                LocalDateTime spokenAt = stageStartTimes.get(assignment.getStepOrder());
                LocalDateTime endedAt = spokenAt.plusSeconds(stageSeconds(steps, assignment.getStepOrder()));
                debateTranscriptRepository.save(
                    DebateTranscript.create(roomRole.getId(), spokenAt, endedAt));
            }
        }

        int firstStageOrder = steps.get(0).getOrder();
        session.beginPreparing(
            firstStageOrder,
            debateStateMachine.speakerIds(session, firstStageOrder),
            INITIAL_PREPARATION_SECONDS,
            now.toEpochMilli());
        try {
            controlExecutor.applyOrThrow(session, sessionBeforeStart(session));
        } catch (LiveKitControlException exception) {
            throw new BusinessException(ErrorCode.DEBATE_MEDIA_CONTROL_FAILED);
        }
        session.advanceStateVersion();
        persistSession(session);

        WaitingRoomStateRes state = WaitingRoomStateRes.of(session);
        statePublisher.publish(DebateRoomStateEventType.DEBATE_PREPARING, state);
        return state;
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
        debateRoomSessionRepository.deleteById(session.getDebateRoomId());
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
