package com.ssafy.MalhaeBom.common.exception;

public class RecordingTerminalImmutableException extends BusinessException {
  public RecordingTerminalImmutableException() {
    super(ErrorCode.RECORDING_TERMINAL_IMMUTABLE);
  }
}
