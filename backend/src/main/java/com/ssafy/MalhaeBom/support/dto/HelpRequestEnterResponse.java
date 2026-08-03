package com.ssafy.MalhaeBom.support.dto;

import com.ssafy.MalhaeBom.livekit.dto.LiveKitTokenResponse;
import java.time.LocalDateTime;

/**
 * 교사가 호출 알림을 눌렀을 때 한 번의 요청으로 받는 입장 정보. 어느 방으로 갈지(debateRoomId, roomStatus)와
 * 실제로 붙을 수 있는지(enterable), 붙을 수 있으면 LiveKit 접속 정보까지 함께 내려준다.
 */
public record HelpRequestEnterResponse(
    Long requestId,
    Long debateRoomId,
    String roomName,
    String debateTopic,
    Long requesterUserId,
    String requesterName,
    String reason,
    String etcText,
    LocalDateTime requestedAt,
    String roomStatus,
    boolean enterable,
    String blockedReason,
    Long notificationId,
    LiveKitTokenResponse livekit) {}
