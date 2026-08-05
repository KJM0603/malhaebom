package com.ssafy.MalhaeBom.livekit;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

/** LiveKit 토큰 서명에 필요한 Backend 전용 설정. */
@ConfigurationProperties(prefix = "livekit")
public record LiveKitProperties(
    String apiKey,
    String apiSecret,
    long tokenTtlSeconds,
    String serverUrl,
    String managementUrl) {

  @ConstructorBinding
  public LiveKitProperties {}

  public LiveKitProperties(
      String apiKey, String apiSecret, long tokenTtlSeconds, String serverUrl) {
    this(apiKey, apiSecret, tokenTtlSeconds, serverUrl, serverUrl);
  }

  /** 기존 Service 단위 테스트와의 호환을 위해 로컬 기본 URL을 사용한다. */
  public LiveKitProperties(String apiKey, String apiSecret, long tokenTtlSeconds) {
    this(
        apiKey,
        apiSecret,
        tokenTtlSeconds,
        "ws://localhost:7880",
        "http://localhost:7880");
  }
}
