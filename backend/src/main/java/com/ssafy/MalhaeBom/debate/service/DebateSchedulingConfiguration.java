package com.ssafy.MalhaeBom.debate.service;

import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 토론 스케줄러가 공유하는 설정과 서버 시계를 등록한다. */
@Configuration
@EnableConfigurationProperties(DebateMediaReconcileProperties.class)
public class DebateSchedulingConfiguration {

  @Bean
  @ConditionalOnMissingBean(Clock.class)
  Clock debateSchedulerClock() {
    return Clock.systemUTC();
  }
}
