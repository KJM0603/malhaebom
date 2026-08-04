package com.ssafy.MalhaeBom.debate.service;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.dto.response.WaitingRoomStateRes;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomSessionRepository;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import com.ssafy.MalhaeBom.livekit.LiveKitParticipantRoleService;
import com.ssafy.MalhaeBom.livekit.exception.LiveKitControlException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class WaitingRoomService {

    private final CurrentUserIdProvider currentUserIdProvider;
    private final UserRepository userRepository;
    private final DebateRoomSessionRepository debateRoomSessionRepository;
    private final DebateRoomAccessService debateRoomAccessService;
    private final DebateRoomLockRegistry roomLockRegistry;
    private final LiveKitParticipantRoleService participantRoleService;

    public WaitingRoomStateRes getState(Long debateRoomId) {
        User user = getCurrentUser();
        return roomLockRegistry.withLock(
            debateRoomId,
            () -> {
                requireRoomAccess(debateRoomId, user.getId());
                return WaitingRoomStateRes.of(findSession(debateRoomId));
            });
    }

    public WaitingRoomStateRes enter(Long debateRoomId) {
        User user = getCurrentUser();
        return update(
            debateRoomId,
            user,
            session -> session.enter(user.getId(), user.getRealName(), user.getProfileImageId()));
    }

    public WaitingRoomStateRes leave(Long debateRoomId) {
        User user = getCurrentUser();
        return roomLockRegistry.withLock(
            debateRoomId,
            () -> {
                requireRoomAccess(debateRoomId, user.getId());
                DebateRoomSession session = findSession(debateRoomId);
                session.validateLeave(user.getId());
                boolean connectionRevoked = revokeConnectionIfParticipant(session, user.getId());
                try {
                    if (!session.leave(user.getId())) {
                        return WaitingRoomStateRes.of(session);
                    }
                    return persist(session);
                } catch (RuntimeException exception) {
                    if (connectionRevoked) {
                        restoreParticipantConnection(session, user.getId());
                    }
                    throw exception;
                }
            });
    }

    public WaitingRoomStateRes toggleSpectator(Long debateRoomId) {
        User user = getCurrentUser();
        return updateRole(
            debateRoomId,
            user,
            session -> session.validateToggleSpectator(user.getId()),
            session -> session.toggleSpectator(user.getId()));
    }

    public WaitingRoomStateRes becomeSpectator(Long debateRoomId) {
        User user = getCurrentUser();
        return updateRole(
            debateRoomId,
            user,
            session -> session.validateBecomeSpectator(user.getId()),
            session ->
                session.becomeSpectator(
                    user.getId(), user.getRealName(), user.getProfileImageId()));
    }

    public WaitingRoomStateRes selectRole(Long debateRoomId, int stepOrder, String side) {
        User user = getCurrentUser();
        return update(
            debateRoomId,
            user,
            session -> session.selectSlot(user.getId(), stepOrder, side));
    }

    public WaitingRoomStateRes releaseRole(Long debateRoomId, int stepOrder, String side) {
        User user = getCurrentUser();
        return update(
            debateRoomId,
            user,
            session -> session.releaseSlot(user.getId(), stepOrder, side));
    }

    public WaitingRoomStateRes resetSelection(Long debateRoomId) {
        User user = getCurrentUser();
        return update(debateRoomId, user, session -> session.resetSelection(user.getId()));
    }

    public WaitingRoomStateRes ready(Long debateRoomId, boolean ready) {
        User user = getCurrentUser();
        return update(debateRoomId, user, session -> session.setReady(user.getId(), ready));
    }

    private WaitingRoomStateRes update(
        Long debateRoomId,
        User user,
        java.util.function.Consumer<DebateRoomSession> mutation) {
        return roomLockRegistry.withLock(
            debateRoomId,
            () -> {
                requireRoomAccess(debateRoomId, user.getId());
                DebateRoomSession session = findSession(debateRoomId);
                mutation.accept(session);
                return persist(session);
            });
    }

    private WaitingRoomStateRes updateRole(
        Long debateRoomId,
        User user,
        java.util.function.Consumer<DebateRoomSession> validation,
        java.util.function.Consumer<DebateRoomSession> mutation) {
        return roomLockRegistry.withLock(
            debateRoomId,
            () -> {
                requireRoomAccess(debateRoomId, user.getId());
                DebateRoomSession session = findSession(debateRoomId);
                validation.accept(session);
                boolean connectionRevoked =
                    revokeConnectionIfParticipant(session, user.getId());
                try {
                    mutation.accept(session);
                    return persist(session);
                } catch (RuntimeException exception) {
                    if (connectionRevoked) {
                        restoreParticipantConnection(session, user.getId());
                    }
                    throw exception;
                }
            });
    }

    private void requireRoomAccess(Long debateRoomId, Long userId) {
        if (!debateRoomAccessService.canAccess(debateRoomId, userId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
    }

    private boolean revokeConnectionIfParticipant(DebateRoomSession session, Long userId) {
        boolean participant =
            session.getMembers().stream()
                .anyMatch(
                    member ->
                        userId.equals(member.getUserId())
                            && DebateRoomSession.ROLE_PARTICIPANT.equals(member.getRole()));
        if (!participant) {
            return false;
        }
        try {
            participantRoleService.revokeParticipantConnection(
                session.getDebateRoomId(), userId);
            return true;
        } catch (LiveKitControlException exception) {
            throw new BusinessException(ErrorCode.DEBATE_MEDIA_CONTROL_FAILED);
        }
    }

    private void restoreParticipantConnection(DebateRoomSession session, Long userId) {
        try {
            participantRoleService.restoreParticipantConnection(
                session.getDebateRoomId(), userId);
        } catch (LiveKitControlException compensationFailure) {
            log.error(
                "대기실 역할 저장 실패 후 LiveKit 참가자 권한 복구에 실패했습니다. roomId={}, userId={}",
                session.getDebateRoomId(),
                userId,
                compensationFailure);
        }
    }

    private DebateRoomSession findSession(Long debateRoomId) {
        return debateRoomSessionRepository
            .findById(debateRoomId)
            .orElseThrow(() -> new BusinessException(ErrorCode.DEBATE_ROOM_SESSION_NOT_FOUND));
    }

    /** Spring Data Redis save가 기존 hash를 교체하므로 별도 delete 없이 상태를 저장한다. */
    private WaitingRoomStateRes persist(DebateRoomSession session) {
        session.advanceStateVersion();
        debateRoomSessionRepository.save(session);
        return WaitingRoomStateRes.of(session);
    }

    private User getCurrentUser() {
        Long currentUserId = currentUserIdProvider.currentUserId();
        User currentUser =
            userRepository
                .findById(currentUserId)
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
        if (currentUser.isWithdrawn()) {
            throw new BusinessException(ErrorCode.ACCOUNT_WITHDRAWN);
        }
        return currentUser;
    }
}
