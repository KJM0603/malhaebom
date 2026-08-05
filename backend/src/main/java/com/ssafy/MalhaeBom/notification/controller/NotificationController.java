package com.ssafy.MalhaeBom.notification.controller;

import com.ssafy.MalhaeBom.common.response.PageResponse;
import com.ssafy.MalhaeBom.notification.dto.NotificationResponse;
import com.ssafy.MalhaeBom.notification.dto.UnreadNotificationCountResponse;
import com.ssafy.MalhaeBom.notification.service.NotificationService;
import com.ssafy.MalhaeBom.notification.service.NotificationStreamService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/notifications")
@SecurityRequirement(name = "bearerAuth")
@SecurityRequirement(name = "dummyUser")
public class NotificationController {

  private final NotificationService notificationService;
  private final NotificationStreamService notificationStreamService;

  @GetMapping
  public ResponseEntity<PageResponse<NotificationResponse>> notifications(
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return ResponseEntity.ok(notificationService.getNotifications(page, size));
  }

  @GetMapping("/unread-count")
  public ResponseEntity<UnreadNotificationCountResponse> unreadCount() {
    return ResponseEntity.ok(notificationService.getUnreadCount());
  }

  @PatchMapping("/{notificationId}/read")
  public ResponseEntity<NotificationResponse> markRead(@PathVariable Long notificationId) {
    return ResponseEntity.ok(notificationService.markRead(notificationId));
  }

  @PatchMapping("/read-all")
  public ResponseEntity<Void> markAllRead() {
    notificationService.markAllRead();
    return ResponseEntity.noContent().build();
  }

  @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  public SseEmitter stream() {
    return notificationStreamService.subscribe(notificationService.currentTeacherId());
  }
}
