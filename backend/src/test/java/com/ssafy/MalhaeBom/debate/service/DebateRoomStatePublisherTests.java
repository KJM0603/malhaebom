package com.ssafy.MalhaeBom.debate.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.ssafy.MalhaeBom.debate.dto.response.DebateRoomStateEvent;
import com.ssafy.MalhaeBom.debate.dto.response.DebateRoomStateEventType;
import com.ssafy.MalhaeBom.debate.dto.response.WaitingRoomStateRes;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class DebateRoomStatePublisherTests {

  private final SimpMessagingTemplate messagingTemplate = mock(SimpMessagingTemplate.class);
  private final DebateRoomStatePublisher publisher =
      new DebateRoomStatePublisher(messagingTemplate);
  private final WaitingRoomStateRes state =
      WaitingRoomStateRes.builder().debateRoomId(10L).stateVersion(3L).build();

  @AfterEach
  void cleanTransactionSynchronization() {
    if (TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.clearSynchronization();
    }
    TransactionSynchronizationManager.setActualTransactionActive(false);
  }

  @Test
  void publishesImmediatelyWithoutTransaction() {
    publisher.publish(DebateRoomStateEventType.TURN_STARTED, state);

    verify(messagingTemplate)
        .convertAndSend(eq("/topic/debate-rooms/10/state"), any(DebateRoomStateEvent.class));
  }

  @Test
  void defersPublicationUntilTransactionCommit() {
    TransactionSynchronizationManager.setActualTransactionActive(true);
    TransactionSynchronizationManager.initSynchronization();

    publisher.publish(DebateRoomStateEventType.DEBATE_FINISHED, state);

    verify(messagingTemplate, never()).convertAndSend(any(String.class), any(Object.class));
    for (TransactionSynchronization synchronization :
        TransactionSynchronizationManager.getSynchronizations()) {
      synchronization.afterCommit();
    }
    verify(messagingTemplate)
        .convertAndSend(eq("/topic/debate-rooms/10/state"), any(DebateRoomStateEvent.class));
  }

  @Test
  void preservesMessageWhenPublishingAfterCommit() {
    TransactionSynchronizationManager.setActualTransactionActive(true);
    TransactionSynchronizationManager.initSynchronization();

    publisher.publish(
        DebateRoomStateEventType.DEBATE_ABORTED, state, "토론이 종료되었습니다");

    for (TransactionSynchronization synchronization :
        TransactionSynchronizationManager.getSynchronizations()) {
      synchronization.afterCommit();
    }

    var eventCaptor = org.mockito.ArgumentCaptor.forClass(DebateRoomStateEvent.class);
    verify(messagingTemplate)
        .convertAndSend(eq("/topic/debate-rooms/10/state"), eventCaptor.capture());
    assertThat(eventCaptor.getValue().getType())
        .isEqualTo(DebateRoomStateEventType.DEBATE_ABORTED);
    assertThat(eventCaptor.getValue().getMessage()).isEqualTo("토론이 종료되었습니다");
  }
}
