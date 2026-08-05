package com.ssafy.MalhaeBom.notification.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.ssafy.MalhaeBom.notification.dto.HelpRequestNotificationEvent;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

class NotificationStreamServiceTests {

  @Test
  void sendsHelpRequestOnlyToTargetTeacherConnections() throws IOException {
    NotificationStreamService service = new NotificationStreamService();
    SseEmitter targetTeacherEmitter = org.mockito.Mockito.mock(SseEmitter.class);
    SseEmitter otherTeacherEmitter = org.mockito.Mockito.mock(SseEmitter.class);
    ConcurrentHashMap<Long, CopyOnWriteArrayList<SseEmitter>> emitters = emitters(service);
    emitters.put(10L, new CopyOnWriteArrayList<>(java.util.List.of(targetTeacherEmitter)));
    emitters.put(11L, new CopyOnWriteArrayList<>(java.util.List.of(otherTeacherEmitter)));

    service.send(event(10L));

    verify(targetTeacherEmitter).send(any(SseEmitter.SseEventBuilder.class));
    verify(otherTeacherEmitter, never()).send(any(SseEmitter.SseEventBuilder.class));
  }

  @Test
  void removesBrokenConnectionWithoutFailingNotificationFlow() throws IOException {
    NotificationStreamService service = new NotificationStreamService();
    SseEmitter brokenEmitter = org.mockito.Mockito.mock(SseEmitter.class);
    ConcurrentHashMap<Long, CopyOnWriteArrayList<SseEmitter>> emitters = emitters(service);
    emitters.put(10L, new CopyOnWriteArrayList<>(java.util.List.of(brokenEmitter)));
    org.mockito.Mockito.doThrow(new IOException("disconnected"))
        .when(brokenEmitter)
        .send(any(SseEmitter.SseEventBuilder.class));

    service.send(event(10L));

    org.assertj.core.api.Assertions.assertThat(emitters).doesNotContainKey(10L);
  }

  @Test
  void heartbeatKeepsSweepingRemainingConnectionsAfterUnexpectedFailure() throws IOException {
    NotificationStreamService service = new NotificationStreamService();
    SseEmitter brokenEmitter = org.mockito.Mockito.mock(SseEmitter.class);
    SseEmitter liveEmitter = org.mockito.Mockito.mock(SseEmitter.class);
    ConcurrentHashMap<Long, CopyOnWriteArrayList<SseEmitter>> emitters = emitters(service);
    emitters.put(10L, new CopyOnWriteArrayList<>(java.util.List.of(brokenEmitter)));
    emitters.put(11L, new CopyOnWriteArrayList<>(java.util.List.of(liveEmitter)));
    org.mockito.Mockito.doThrow(new RuntimeException("unexpected transport failure"))
        .when(brokenEmitter)
        .send(any(SseEmitter.SseEventBuilder.class));

    service.sendHeartbeat();

    org.assertj.core.api.Assertions.assertThat(emitters).doesNotContainKey(10L);
    verify(liveEmitter).send(any(SseEmitter.SseEventBuilder.class));
  }

  @SuppressWarnings("unchecked")
  private ConcurrentHashMap<Long, CopyOnWriteArrayList<SseEmitter>> emitters(
      NotificationStreamService service) {
    return (ConcurrentHashMap<Long, CopyOnWriteArrayList<SseEmitter>>)
        ReflectionTestUtils.getField(service, "emitters");
  }

  private HelpRequestNotificationEvent event(Long recipientUserId) {
    return new HelpRequestNotificationEvent(
        recipientUserId,
        31L,
        12L,
        7L,
        "토론방",
        20L,
        "테스트 학생",
        "OTHER",
        "도와주세요",
        LocalDateTime.now());
  }
}
