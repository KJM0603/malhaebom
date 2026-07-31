package com.ssafy.MalhaeBom.common.exception;

public class RecordingCallbackConflictException extends BusinessException {
  public RecordingCallbackConflictException() { super(ErrorCode.EVENT_PAYLOAD_CONFLICT); }
}
