package com.ssafy.MalhaeBom.notification.dto;

import java.time.LocalDateTime;

public record HelpRequestNotificationEvent(
    Long recipientUserId,
    Long notificationId,
    Long requestId,
    Long debateRoomId,
    String roomName,
    Long requesterUserId,
    String requesterName,
    String reason,
    String etcText,
    LocalDateTime createdAt) {}
