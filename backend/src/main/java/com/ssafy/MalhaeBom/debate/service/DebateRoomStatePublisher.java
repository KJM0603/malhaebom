package com.ssafy.MalhaeBom.debate.service;

import com.ssafy.MalhaeBom.debate.dto.response.DebateRoomStateEvent;
import com.ssafy.MalhaeBom.debate.dto.response.DebateRoomStateEventType;
import com.ssafy.MalhaeBom.debate.dto.response.WaitingRoomStateRes;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** 토론방 상태를 대기실과 토론 진행 중에 공통으로 broadcast한다. */
@Service
@RequiredArgsConstructor
public class DebateRoomStatePublisher {

    private static final String STATE_TOPIC = "/topic/debate-rooms/%d/state";

    private final SimpMessagingTemplate messagingTemplate;

    public void publish(DebateRoomStateEventType type, WaitingRoomStateRes state) {
        publish(type, state, null);
    }

    public void publish(
        DebateRoomStateEventType type, WaitingRoomStateRes state, String message) {
        if (TransactionSynchronizationManager.isActualTransactionActive()
            && TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        publishImmediately(type, state, message);
                    }
                });
            return;
        }
        publishImmediately(type, state, message);
    }

    public void publishImmediately(DebateRoomStateEventType type, WaitingRoomStateRes state) {
        publishImmediately(type, state, null);
    }

    public void publishImmediately(
        DebateRoomStateEventType type, WaitingRoomStateRes state, String message) {
        DebateRoomStateEvent event = DebateRoomStateEvent.of(type, state, message);
        messagingTemplate.convertAndSend(topic(state.getDebateRoomId()), event);
    }

    private String topic(Long debateRoomId) {
        return String.format(STATE_TOPIC, debateRoomId);
    }
}
