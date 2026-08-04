package com.ssafy.MalhaeBom.notification.service;

import com.ssafy.MalhaeBom.notification.dto.HelpRequestNotificationEvent;
import java.io.IOException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.scheduling.annotation.Scheduled;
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
      } catch (Exception exception) {
        // 끊어진 연결 하나 때문에 같은 사용자의 나머지 연결이 알림을 놓치면 안 된다.
        remove(event.recipientUserId(), emitter);
      }
    }
  }

  /**
   * 호출이 없는 동안 연결이 완전히 조용하면 프록시 read timeout에 끊겨 브라우저에 network error가
   * 뜬다. 주기적으로 주석 프레임을 보내 연결을 살려 두고, 죽은 emitter는 여기서 정리한다.
   */
  @Scheduled(fixedDelayString = "${app.notification.stream-heartbeat-ms:15000}")
  public void sendHeartbeat() {
    emitters.forEach(
        (userId, userEmitters) -> {
          for (SseEmitter emitter : userEmitters) {
            try {
              emitter.send(SseEmitter.event().comment("heartbeat"));
            } catch (Exception exception) {
              // 끊어진 연결 하나 때문에 이번 주기의 나머지 heartbeat가 중단되면 안 된다.
              remove(userId, emitter);
            }
          }
        });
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
