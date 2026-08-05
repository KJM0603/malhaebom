package com.ssafy.MalhaeBom.evaluation;

import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRepository;
import com.ssafy.MalhaeBom.evaluation.EvaluationMessages.EvaluationResultMessage;
import com.ssafy.MalhaeBom.evaluation.EvaluationMessages.GrowthResultMessage;
import com.ssafy.MalhaeBom.evaluation.EvaluationReportWriter.StoredEvaluation;
import com.ssafy.MalhaeBom.report.repository.FinalReportRepository;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * AI가 발행한 평가·성장 결과를 저장한다. 메시지는 재전달될 수 있으므로
 * 저장 전 존재 검사를 통해 멱등하게 처리하고, 반복 실패는 재시도 후 DLQ로 보낸다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EvaluationResultListener {

  private final DebateRoomRepository debateRoomRepository;
  private final FinalReportRepository finalReportRepository;
  private final EvaluationReportWriter reportWriter;
  private final EvaluationRequestPublisher publisher;
  private final MeterRegistry meterRegistry;

  @RabbitListener(queues = EvaluationMessages.EVALUATION_RESULT_QUEUE)
  public void onEvaluationResult(EvaluationResultMessage message) {
    Long debateRoomId = message.debateRoomId();
    if (debateRoomId == null) {
      log.warn("Evaluation result without debateRoomId ignored");
      return;
    }
    if (!EvaluationMessages.STATUS_COMPLETED.equals(message.status())) {
      log.error("AI evaluation failed: debateRoomId={}, failureCode={}",
          debateRoomId, message.failureCode());
      recordPipeline("evaluation.pipeline", message.requestedAt(), "failure");
      return;
    }
    // 큐에서 대기하는 사이 방이 강제 종료·삭제되었을 수 있다.
    if (!debateRoomRepository.existsByIdAndDeletedAtIsNull(debateRoomId)) {
      log.info("Evaluation result skipped, room deleted: debateRoomId={}", debateRoomId);
      recordPipeline("evaluation.pipeline", message.requestedAt(), "skipped");
      return;
    }
    if (finalReportRepository.existsById(debateRoomId)) {
      recordPipeline("evaluation.pipeline", message.requestedAt(), "skipped");
      return;
    }
    StoredEvaluation stored;
    try {
      stored = reportWriter.save(debateRoomId, message.result());
    } catch (BusinessException exception) {
      if (exception.errorCode() == ErrorCode.EVALUATION_ALREADY_EXISTS) {
        recordPipeline("evaluation.pipeline", message.requestedAt(), "skipped");
        return;
      }
      recordPipeline("evaluation.pipeline", message.requestedAt(), "failure");
      throw exception;
    }
    for (Long userId : stored.userIds()) {
      publisher.publishGrowth(userId);
    }
    recordPipeline("evaluation.pipeline", message.requestedAt(), "success");
    log.info("Debate evaluation stored: debateRoomId={}, individualReports={}",
        debateRoomId, stored.userIds().size());
  }

  @RabbitListener(queues = EvaluationMessages.GROWTH_RESULT_QUEUE)
  public void onGrowthResult(GrowthResultMessage message) {
    Long userId = message.userId();
    if (userId == null) {
      log.warn("Growth result without userId ignored");
      return;
    }
    if (!EvaluationMessages.STATUS_COMPLETED.equals(message.status())) {
      log.error("AI growth generation failed: userId={}, failureCode={}",
          userId, message.failureCode());
      recordPipeline("growth.pipeline", message.requestedAt(), "failure");
      return;
    }
    boolean saved = reportWriter.saveGrowth(userId, message.result());
    recordPipeline("growth.pipeline", message.requestedAt(), saved ? "success" : "skipped");
  }

  /** 요청 발행 시각부터 결과 저장까지의 소요 시간을 기록한다. */
  private void recordPipeline(String metricName, Instant requestedAt, String outcome) {
    Instant now = Instant.now();
    if (requestedAt == null || requestedAt.isAfter(now)) {
      return;
    }
    Timer.builder(metricName)
        .description("평가 요청 발행부터 결과 저장 완료까지 걸린 시간")
        .tag("outcome", outcome)
        .register(meterRegistry)
        .record(Duration.between(requestedAt, now));
  }
}
