package com.ssafy.MalhaeBom.support.dto;

import com.ssafy.MalhaeBom.support.domain.HelpRequestLog;
import java.time.LocalDateTime;

public record CreateHelpRequestResponse(
    Long requestId,
    Long debateRoomId,
    Long requesterUserId,
    Long targetTeacherUserId,
    String reason,
    String etcText,
    LocalDateTime createdAt) {

  public static CreateHelpRequestResponse from(HelpRequestLog log) {
    return new CreateHelpRequestResponse(
        log.getId(),
        log.getDebateRoomId(),
        log.getRequesterUserId(),
        log.getHandledByUserId(),
        log.getReason(),
        log.getEtcText(),
        log.getCreatedAt());
  }
}
