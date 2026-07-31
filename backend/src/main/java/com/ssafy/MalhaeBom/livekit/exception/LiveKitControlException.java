package com.ssafy.MalhaeBom.livekit.exception;

/** LiveKit 권한 반영 실패를 나타낸다. */
public class LiveKitControlException extends RuntimeException {

  public LiveKitControlException(String message) {
    super(message);
  }

  public LiveKitControlException(String message, Throwable cause) {
    super(message, cause);
  }
}
