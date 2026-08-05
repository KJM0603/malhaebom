package com.ssafy.MalhaeBom.evaluation;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 평가 파이프라인의 RabbitMQ 토폴로지. 큐는 모두 durable이며 소비 실패 시
 * 같은 routing key의 DLQ로 dead-letter된다. AI consumer도 동일한 인자로
 * 큐를 선언하므로 이 구성을 바꾸면 AI 쪽도 함께 바꿔야 한다.
 */
@Configuration
public class EvaluationMessagingConfiguration {

  /**
   * 메시지 날짜를 AI가 기대하는 ISO-8601 문자열로 직렬화한다.
   * 프로젝트 전체가 Jackson 2(com.fasterxml) 기반이라 Jackson 3용
   * JacksonJsonMessageConverter로는 JsonNode 필드를 다룰 수 없다.
   */
  @Bean
  @SuppressWarnings("removal")
  MessageConverter evaluationMessageConverter(
      @Qualifier("evaluationObjectMapper") ObjectMapper evaluationObjectMapper) {
    return new Jackson2JsonMessageConverter(evaluationObjectMapper);
  }

  @Bean
  DirectExchange evaluationExchange() {
    return new DirectExchange(EvaluationMessages.EXCHANGE, true, false);
  }

  @Bean
  DirectExchange evaluationDeadLetterExchange() {
    return new DirectExchange(EvaluationMessages.DEAD_LETTER_EXCHANGE, true, false);
  }

  @Bean
  Declarables evaluationQueues(
      DirectExchange evaluationExchange,
      DirectExchange evaluationDeadLetterExchange) {
    List<Declarable> declarables = new ArrayList<>();
    for (String[] queueAndKey : new String[][] {
        {EvaluationMessages.EVALUATION_REQUEST_QUEUE,
            EvaluationMessages.EVALUATION_REQUEST_ROUTING_KEY},
        {EvaluationMessages.EVALUATION_RESULT_QUEUE,
            EvaluationMessages.EVALUATION_RESULT_ROUTING_KEY},
        {EvaluationMessages.GROWTH_REQUEST_QUEUE,
            EvaluationMessages.GROWTH_REQUEST_ROUTING_KEY},
        {EvaluationMessages.GROWTH_RESULT_QUEUE,
            EvaluationMessages.GROWTH_RESULT_ROUTING_KEY}}) {
      String queueName = queueAndKey[0];
      String routingKey = queueAndKey[1];
      Queue queue = QueueBuilder.durable(queueName)
          .deadLetterExchange(EvaluationMessages.DEAD_LETTER_EXCHANGE)
          .deadLetterRoutingKey(routingKey)
          .build();
      Queue deadLetterQueue = QueueBuilder.durable(routingKey + ".dlq").build();
      declarables.add(queue);
      declarables.add(deadLetterQueue);
      declarables.add(BindingBuilder.bind(queue).to(evaluationExchange).with(routingKey));
      declarables.add(
          BindingBuilder.bind(deadLetterQueue).to(evaluationDeadLetterExchange).with(routingKey));
    }
    return new Declarables(declarables);
  }
}
