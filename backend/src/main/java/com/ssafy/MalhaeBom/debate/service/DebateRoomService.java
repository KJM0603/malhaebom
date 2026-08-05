package com.ssafy.MalhaeBom.debate.service;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.debate.domain.DebateRoom;
import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.dto.request.DebateRoomCreateReq;
import com.ssafy.MalhaeBom.debate.dto.response.DebateRoomCommonRes;
import com.ssafy.MalhaeBom.debate.dto.response.DebateRoomDetailRes;
import com.ssafy.MalhaeBom.debate.dto.response.DebateRoomListRes;
import com.ssafy.MalhaeBom.debate.dto.response.DebateRoomStateEventType;
import com.ssafy.MalhaeBom.debate.dto.response.WaitingRoomStateRes;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomSessionRepository;
import com.ssafy.MalhaeBom.group.domain.GroupMemberId;
import com.ssafy.MalhaeBom.group.repository.GroupMemberRepository;
import com.ssafy.MalhaeBom.group.repository.LearningGroupRepository;
import com.ssafy.MalhaeBom.moderation.service.BannedWordFilter;
import com.ssafy.MalhaeBom.recording.RecorderSessionService;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.domain.UserRole;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class DebateRoomService {

    private static final String STATUS_WAITING = "WAITING";
    private static final int PAGE_SIZE = 10;

    private final CurrentUserIdProvider currentUserIdProvider;
    private final UserRepository userRepository;
    private final LearningGroupRepository learningGroupRepository;
    private final GroupMemberRepository groupMemberRepository;
    private final DebateRoomRepository debateRoomRepository;
    private final DebateRoomSessionRepository debateRoomSessionRepository;
    private final DebateStageDeadlineSynchronizer stageDeadlineSynchronizer;
    private final DebateMediaReconcileSynchronizer mediaReconcileSynchronizer;
    private final DebateRoomStatePublisher debateRoomStatePublisher;
    private final DebateRoomLockRegistry roomLockRegistry;
    private final RecorderSessionService recorderSessionService;
    private final BannedWordFilter bannedWordFilter;

    @Transactional
    public DebateRoomCommonRes createDebateRoom(DebateRoomCreateReq request) {

        User user = getCurrentUser();

        if (bannedWordFilter.containsBannedWord(request.getRoomName())) {
            throw new BusinessException(ErrorCode.DEBATE_ROOM_NAME_BANNED_WORD);
        }

        validateGroupExistence(request.getGroupId());
        requireGroupOwnerOrMember(user.getId(), request.getGroupId());

        DebateRoom debateRoom = DebateRoom.create(
            request.getRoomName(),
            request.getDebateTopic(),
            request.getDebateType(),
            user.getId(),
            request.getGroupId());

        DebateRoom savedDebateRoom = debateRoomRepository.save(debateRoom);

        debateRoomSessionRepository.save(toSession(savedDebateRoom.getId(), user.getId(), request));

        return DebateRoomCommonRes.from(savedDebateRoom.getId());
    }

    /**
     * 그룹별 토론방 목록 조회(생성 최신순, 페이지당 10개 - QueryDSL)
     */
    public DebateRoomListRes readDebateRoomList(Long groupId, int page) {

        validateGroupExistence(groupId);

        Pageable pageable = PageRequest.of(Math.max(page, 0), PAGE_SIZE);

        Page<DebateRoom> debateRoomPage = debateRoomRepository.searchByGroup(groupId, pageable);

        List<Long> hostUserIds = debateRoomPage.getContent().stream()
            .map(DebateRoom::getHostUserId)
            .distinct()
            .toList();
        Map<Long, String> hostNamesById = userRepository.findAllById(hostUserIds).stream()
            .collect(Collectors.toMap(User::getId, User::getRealName));

        List<Long> debateRoomIds = debateRoomPage.getContent().stream()
            .map(DebateRoom::getId)
            .toList();
        Map<Long, DebateRoomSession> sessionsById = new HashMap<>();
        debateRoomSessionRepository.findAllById(debateRoomIds)
            .forEach(session -> sessionsById.put(session.getDebateRoomId(), session));

        List<DebateRoomDetailRes> details = debateRoomPage.getContent().stream()
            .map(debateRoom -> {
                DebateRoomSession session = sessionsById.get(debateRoom.getId());
                List<DebateRoomSession.Member> members =
                    session != null ? session.getMembers() : List.<DebateRoomSession.Member>of();
                int participantCount = (int) members.stream()
                    .filter(member -> DebateRoomSession.ROLE_PARTICIPANT.equals(member.getRole()))
                    .count();
                int spectatorCount = (int) members.stream()
                    .filter(member -> DebateRoomSession.ROLE_SPECTATOR.equals(member.getRole()))
                    .count();

                return DebateRoomDetailRes.from(
                    debateRoom,
                    hostNamesById.get(debateRoom.getHostUserId()),
                    resolveStatus(debateRoom, session),
                    participantCount,
                    spectatorCount);
            })
            .toList();

        return DebateRoomListRes.of(debateRoomPage, details);
    }

    /**
     * Redis 세션이 살아 있으면 세션 상태를 그대로 사용한다.
     * 세션이 TTL(6시간)로 사라졌다면 정상 종료 여부와 무관하게 더 이상 입장할 수 없는 상태이므로
     * 종료(FINISHED)로 간주해 목록/메인페이지에서 노출되지 않게 한다.
     */
    private String resolveStatus(DebateRoom debateRoom, DebateRoomSession session) {

        if (session != null && session.getStatus() != null) {
            return session.getStatus();
        }
        return DebateRoomSession.STATUS_FINISHED;
    }

    /**
     * 토론방 삭제
     */
    @Transactional
    public DebateRoomCommonRes deleteDebateRoom(Long debateRoomId) {

        User user = getCurrentUser();
        requireTeacher(user);

        return roomLockRegistry.withLock(
            debateRoomId,
            () -> deleteDebateRoomLocked(debateRoomId, user));
    }

    private DebateRoomCommonRes deleteDebateRoomLocked(Long debateRoomId, User user) {

        DebateRoom debateRoom = findDebateRoom(debateRoomId);
        requireManagedGroup(user.getId(), debateRoom.getGroupId());

        debateRoomSessionRepository.findById(debateRoomId).ifPresent(session -> {
            DebateRoomSession abortedSession = session.copy();
            abortedSession.finish();
            debateRoomStatePublisher.publish(
                DebateRoomStateEventType.DEBATE_ABORTED,
                WaitingRoomStateRes.of(abortedSession),
                "토론이 종료되었습니다");
            cancelRecorderIfActive(debateRoomId, session);
        });

        debateRoom.softDelete();
        debateRoomSessionRepository.deleteById(debateRoomId);
        stageDeadlineSynchronizer.remove(debateRoomId);
        mediaReconcileSynchronizer.remove(debateRoomId);

        return DebateRoomCommonRes.from(debateRoom.getId());
    }

    private void cancelRecorderIfActive(Long debateRoomId, DebateRoomSession session) {

        if (!isActiveDebate(session) || session.getRecorderSessionId() == null) {
            return;
        }

        try {
            recorderSessionService.cancel(
                debateRoomId,
                session.getRecorderSessionId(),
                "ROOM_DELETED");
        } catch (RuntimeException cancelFailure) {
            log.warn(
                "Recorder cancellation failed during room deletion. roomId={}, sessionId={}",
                debateRoomId,
                session.getRecorderSessionId(),
                cancelFailure);
        }
    }

    private boolean isActiveDebate(DebateRoomSession session) {

        return DebateRoomSession.STATUS_PREPARING.equals(session.getStatus())
            || DebateRoomSession.STATUS_IN_PROGRESS.equals(session.getStatus());
    }

    private void requireTeacher(User user) {

        if (user.getRole() != UserRole.ROLE_TEACHER) {

            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
    }

    private void requireManagedGroup(Long userId, Long groupId) {
        if (!learningGroupRepository.existsByGroupIdAndOwnerUserId(groupId, userId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
    }

    /** 그룹 소유자(교사)뿐 아니라 그룹 구성원(학생)도 토론방을 만들 수 있다. */
    private void requireGroupOwnerOrMember(Long userId, Long groupId) {
        boolean owner = learningGroupRepository.existsByGroupIdAndOwnerUserId(groupId, userId);
        boolean member = groupMemberRepository.existsById(new GroupMemberId(userId, groupId));
        if (!owner && !member) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
    }

    private DebateRoomSession toSession(
        Long debateRoomId, Long hostUserId, DebateRoomCreateReq request) {

        List<DebateRoomSession.Step> steps = request.getSteps().stream()
            .flatMap(step -> expandedSides(step.getSide())
                .map(side -> DebateRoomSession.Step.builder()
                    .order(step.getOrder())
                    .side(side)
                    .label(step.getLabel())
                    .seconds(step.getSeconds())
                    .build()))
            .toList();

        List<DebateRoomSession.RoleAssignment> roleAssignments = request.getSteps().stream()
            .flatMap(step -> expandedSides(step.getSide())
                .map(side -> DebateRoomSession.RoleAssignment.builder()
                    .stepOrder(step.getOrder())
                    .side(side)
                    .roleLabel(step.getLabel())
                    .userId(null)
                    .build()))
            .toList();

        return DebateRoomSession.builder()
            .debateRoomId(debateRoomId)
            .hostUserId(hostUserId)
            .teacherUserId(
                learningGroupRepository.findById(request.getGroupId())
                    .orElseThrow(() -> new BusinessException(ErrorCode.GROUP_NOT_FOUND))
                    .getOwnerUserId())
            .roomName(request.getRoomName())
            .debateTopic(request.getDebateTopic())
            .debateType(request.getDebateType())
            .participantCount(request.getParticipantCount())
            .prepBetweenEnabled(request.getPrepBetweenEnabled())
            .prepBetweenSeconds(request.getPrepBetweenSeconds())
            .prepFinalEnabled(request.getPrepFinalEnabled())
            .prepFinalSeconds(request.getPrepFinalSeconds())
            .status(STATUS_WAITING)
            .steps(steps)
            .roleAssignments(roleAssignments)
            .build();
    }

    private Stream<String> expandedSides(String side) {
        if ("both".equals(side)) {
            return Stream.of(DebateRoomSession.SIDE_PRO, DebateRoomSession.SIDE_CON);
        }
        return Stream.of(side);
    }

    private DebateRoom findDebateRoom(Long debateRoomId) {

        return debateRoomRepository.findById(debateRoomId)
            .orElseThrow(() -> new BusinessException(ErrorCode.DEBATE_ROOM_NOT_FOUND));
    }

    private void validateGroupExistence(Long groupId) {

        if (!learningGroupRepository.existsById(groupId)) {

            throw new BusinessException(ErrorCode.GROUP_NOT_FOUND);
        }
    }

    private User getCurrentUser() {

        Long currentUserId = currentUserIdProvider.currentUserId();

        User currentUser = userRepository.findById(currentUserId)
            .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));

        if (currentUser.isWithdrawn()) {

            throw new BusinessException(ErrorCode.ACCOUNT_WITHDRAWN);
        }

        return currentUser;
    }
}
