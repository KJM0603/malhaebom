package com.ssafy.MalhaeBom.evaluation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.jvm.ExecutorServiceMetrics;
import java.util.Collections;
import java.util.concurrent.Executor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration
@EnableAsync
public class EvaluationAsyncConfiguration {

  /**
   * AI 서버는 날짜를 ISO-8601 문자열로만 받는다. 순수 Jackson 기본값은 WRITE_DATES_AS_TIMESTAMPS가
   * 켜져 있어 LocalDateTime을 숫자 배열로 직렬화하므로, 여기서 명시적으로 끈다.
   */
  @Bean
  ObjectMapper evaluationObjectMapper() {
    return JsonMapper.builder()
        .findAndAddModules()
        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
        .build();
  }

  @Bean(name = "evaluationTaskExecutor")
  Executor evaluationTaskExecutor(MeterRegistry meterRegistry) {
    ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
    executor.setCorePoolSize(1);
    executor.setMaxPoolSize(1);
    executor.setQueueCapacity(50);
    executor.setThreadNamePrefix("evaluation-");
    executor.initialize();
    // 평가 작업이 단일 worker에서 얼마나 대기하는지 executor.queued 등으로 노출한다.
    new ExecutorServiceMetrics(
        executor.getThreadPoolExecutor(), "evaluation", Collections.emptyList())
        .bindTo(meterRegistry);
    return executor;
  }
}
