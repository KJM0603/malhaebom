package com.ssafy.MalhaeBom.notification.dto;

import com.ssafy.MalhaeBom.notification.domain.Notification;
import java.time.LocalDateTime;

public record NotificationResponse(
    Long notificationId,
    String type,
    Long referenceId,
    String message,
    boolean read,
    LocalDateTime createdAt) {

  public static NotificationResponse from(Notification notification) {
    return new NotificationResponse(
        notification.getId(),
        notification.getType(),
        notification.getReferenceId(),
        notification.getMessage(),
        notification.isRead(),
        notification.getCreatedAt());
  }
}
