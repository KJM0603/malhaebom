package com.ssafy.MalhaeBom.evaluation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import java.util.concurrent.Executor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration
@EnableAsync
public class EvaluationAsyncConfiguration {

  @Bean
  ObjectMapper evaluationObjectMapper() {
    return JsonMapper.builder().findAndAddModules().build();
  }

  @Bean(name = "evaluationTaskExecutor")
  Executor evaluationTaskExecutor() {
    ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
    executor.setCorePoolSize(1);
    executor.setMaxPoolSize(1);
    executor.setQueueCapacity(50);
    executor.setThreadNamePrefix("evaluation-");
    executor.initialize();
    return executor;
  }
}
