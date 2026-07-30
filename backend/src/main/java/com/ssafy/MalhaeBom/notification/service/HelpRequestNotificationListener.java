package com.ssafy.MalhaeBom.notification.service;

import com.ssafy.MalhaeBom.notification.dto.HelpRequestNotificationEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
public class HelpRequestNotificationListener {

  private final NotificationStreamService notificationStreamService;

  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
  public void onHelpRequest(HelpRequestNotificationEvent event) {
    notificationStreamService.send(event);
  }
}
