package com.ssafy.MalhaeBom.livekit.exception;

/** LiveKit 토큰 생성에 필요한 설정이 누락되었을 때 발생하는 예외. */
public class LiveKitConfigurationException extends RuntimeException {

  public LiveKitConfigurationException(String message) {
    super(message);
  }
}
