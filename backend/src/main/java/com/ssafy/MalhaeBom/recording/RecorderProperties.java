package com.ssafy.MalhaeBom.recording;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "recorder")
public record RecorderProperties(
    String aiBaseUrl,
    String backendCallbackToken,
    String aiToBackendToken,
    int connectTimeoutMillis,
    int readTimeoutMillis,
    int maxRetries,
    int transitionConnectTimeoutMillis,
    int transitionReadTimeoutMillis,
    int transitionMaxRetries,
    int resultTimeoutSeconds,
    int maxClockSkewMillis) {
  public RecorderProperties {
    connectTimeoutMillis = connectTimeoutMillis <= 0 ? 2_000 : connectTimeoutMillis;
    readTimeoutMillis = readTimeoutMillis <= 0 ? 35_000 : readTimeoutMillis;
    maxRetries = maxRetries < 0 ? 2 : maxRetries;
    transitionConnectTimeoutMillis = transitionConnectTimeoutMillis <= 0 ? 500
        : transitionConnectTimeoutMillis;
    transitionReadTimeoutMillis = transitionReadTimeoutMillis <= 0 ? 1_000
        : transitionReadTimeoutMillis;
    transitionMaxRetries = transitionMaxRetries < 0 ? 1 : transitionMaxRetries;
    resultTimeoutSeconds = resultTimeoutSeconds <= 0 ? 300 : resultTimeoutSeconds;
    maxClockSkewMillis = maxClockSkewMillis <= 0 ? 250 : maxClockSkewMillis;
  }
}
