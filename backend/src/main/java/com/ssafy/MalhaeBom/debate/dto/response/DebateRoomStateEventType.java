package com.ssafy.MalhaeBom.debate.dto.response;

public enum DebateRoomStateEventType {
    WAITING_ROOM_UPDATED,
    DEBATE_CONNECTING,
    DEBATE_PREPARING,
    DEBATE_STARTED,
    TURN_STARTED,
    TURN_ENDED,
    TRANSCRIPT_UPDATED,
    CONTROL_RETRYING,
    CONTROL_FAILED,
    DEBATE_FINISHED,
    DEBATE_ABORTED
}
