package com.ssafy.MalhaeBom.notification.service;

import com.ssafy.MalhaeBom.notification.dto.HelpRequestNotificationEvent;
import java.io.IOException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Service
public class NotificationStreamService {

  private static final long TIMEOUT_MILLIS = 30L * 60L * 1_000L;
  private final ConcurrentHashMap<Long, CopyOnWriteArrayList<SseEmitter>> emitters =
      new ConcurrentHashMap<>();

  public SseEmitter subscribe(Long userId) {
    SseEmitter emitter = new SseEmitter(TIMEOUT_MILLIS);
    emitters.computeIfAbsent(userId, ignored -> new CopyOnWriteArrayList<>()).add(emitter);
    emitter.onCompletion(() -> remove(userId, emitter));
    emitter.onTimeout(() -> remove(userId, emitter));
    emitter.onError(ignored -> remove(userId, emitter));
    try {
      emitter.send(SseEmitter.event().name("connected").data("connected"));
    } catch (IOException exception) {
      remove(userId, emitter);
      emitter.completeWithError(exception);
    }
    return emitter;
  }

  public void send(HelpRequestNotificationEvent event) {
    for (SseEmitter emitter : emitters.getOrDefault(event.recipientUserId(), new CopyOnWriteArrayList<>())) {
      try {
        emitter.send(
            SseEmitter.event()
                .name("help-request")
                .id(String.valueOf(event.notificationId()))
                .data(event));
      } catch (IOException | IllegalStateException exception) {
        remove(event.recipientUserId(), emitter);
      }
    }
  }

  private void remove(Long userId, SseEmitter emitter) {
    CopyOnWriteArrayList<SseEmitter> userEmitters = emitters.get(userId);
    if (userEmitters == null) {
      return;
    }
    userEmitters.remove(emitter);
    if (userEmitters.isEmpty()) {
      emitters.remove(userId, userEmitters);
    }
  }
}
