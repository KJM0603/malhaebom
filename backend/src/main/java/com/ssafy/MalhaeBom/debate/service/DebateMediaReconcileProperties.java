package com.ssafy.MalhaeBom.debate.service;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** 주기적 LiveKit 정책 재조정의 간격과 한 tick 처리량을 정의한다. */
@ConfigurationProperties(prefix = "debate.media-reconcile")
public record DebateMediaReconcileProperties(long intervalMillis, int batchSize) {

  private static final long DEFAULT_INTERVAL_MILLIS = 5_000L;
  private static final int DEFAULT_BATCH_SIZE = 100;

  public DebateMediaReconcileProperties {
    intervalMillis = intervalMillis <= 0 ? DEFAULT_INTERVAL_MILLIS : intervalMillis;
    batchSize = batchSize <= 0 ? DEFAULT_BATCH_SIZE : batchSize;
  }
}
