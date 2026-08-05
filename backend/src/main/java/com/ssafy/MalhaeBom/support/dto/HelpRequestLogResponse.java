package com.ssafy.MalhaeBom.support.dto;

import com.ssafy.MalhaeBom.support.domain.HelpRequestLog;
import java.time.LocalDateTime;

public record HelpRequestLogResponse(
    Long requestId,
    Long debateRoomId,
    String roomName,
    Long requesterUserId,
    String requesterName,
    Integer requesterProfileImageId,
    String reason,
    String etcText,
    LocalDateTime createdAt,
    Long targetTeacherUserId,
    String targetTeacherName) {

  public static HelpRequestLogResponse from(HelpRequestLog log) {
    return new HelpRequestLogResponse(
        log.getId(),
        log.getDebateRoomId(),
        log.getDebateRoom().getRoomName(),
        log.getRequesterUserId(),
        log.getRequester().getRealName(),
        log.getRequester().getProfileImageId(),
        log.getReason(),
        log.getEtcText(),
        log.getCreatedAt(),
        log.getHandledByUserId(),
        log.getHandler() == null ? null : log.getHandler().getRealName());
  }
}
