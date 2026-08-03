package com.ssafy.MalhaeBom.debate.service;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.dto.response.WaitingRoomStateRes;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomSessionRepository;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class WaitingRoomService {

    private final CurrentUserIdProvider currentUserIdProvider;
    private final UserRepository userRepository;
    private final DebateRoomSessionRepository debateRoomSessionRepository;

    public WaitingRoomStateRes getState(Long debateRoomId) {
        return WaitingRoomStateRes.of(findSession(debateRoomId));
    }

    public WaitingRoomStateRes enter(Long debateRoomId) {
        User user = getCurrentUser();
        DebateRoomSession session = findSession(debateRoomId);
        session.enter(user.getId(), user.getRealName());
        return persist(session);
    }

    public WaitingRoomStateRes leave(Long debateRoomId) {
        User user = getCurrentUser();
        DebateRoomSession session = findSession(debateRoomId);
        session.leave(user.getId());
        return persist(session);
    }

    public WaitingRoomStateRes toggleSpectator(Long debateRoomId) {
        User user = getCurrentUser();
        DebateRoomSession session = findSession(debateRoomId);
        session.toggleSpectator(user.getId());
        return persist(session);
    }

    public WaitingRoomStateRes becomeSpectator(Long debateRoomId) {
        User user = getCurrentUser();
        DebateRoomSession session = findSession(debateRoomId);
        session.becomeSpectator(user.getId(), user.getRealName());
        return persist(session);
    }

    public WaitingRoomStateRes selectRole(Long debateRoomId, int stepOrder) {
        User user = getCurrentUser();
        DebateRoomSession session = findSession(debateRoomId);
        session.selectSlot(user.getId(), stepOrder);
        return persist(session);
    }

    public WaitingRoomStateRes resetSelection(Long debateRoomId) {
        User user = getCurrentUser();
        DebateRoomSession session = findSession(debateRoomId);
        session.resetSelection(user.getId());
        return persist(session);
    }

    public WaitingRoomStateRes ready(Long debateRoomId, boolean ready) {
        User user = getCurrentUser();
        DebateRoomSession session = findSession(debateRoomId);
        session.setReady(user.getId(), ready);
        return persist(session);
    }

    public WaitingRoomStateRes start(Long debateRoomId) {
        User user = getCurrentUser();
        DebateRoomSession session = findSession(debateRoomId);
        session.start(user.getId());
        return persist(session);
    }

    private DebateRoomSession findSession(Long debateRoomId) {
        return debateRoomSessionRepository
            .findById(debateRoomId)
            .orElseThrow(() -> new BusinessException(ErrorCode.DEBATE_ROOM_SESSION_NOT_FOUND));
    }

    /** 컬렉션 필드가 줄어드는 경우 Redis 해시에 잔여 필드가 남지 않도록 지운 뒤 다시 저장한다. */
    private WaitingRoomStateRes persist(DebateRoomSession session) {
        debateRoomSessionRepository.deleteById(session.getDebateRoomId());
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
