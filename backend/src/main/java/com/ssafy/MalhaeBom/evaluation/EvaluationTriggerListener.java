package com.ssafy.MalhaeBom.evaluation;

import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.debate.domain.DebateTranscriptStatus;
import com.ssafy.MalhaeBom.debate.repository.DebateTranscriptRepository;
import com.ssafy.MalhaeBom.recording.RecordingResultService.TranscriptFinalizedEvent;
import com.ssafy.MalhaeBom.report.repository.FinalReportRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Slf4j
@Component
@RequiredArgsConstructor
public class EvaluationTriggerListener {
  private final DebateTranscriptRepository transcriptRepository;
  private final FinalReportRepository finalReportRepository;
  private final EvaluationRequestPublisher evaluationRequestPublisher;

  @Async("evaluationTaskExecutor")
  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
  public void afterTranscriptFinalized(TranscriptFinalizedEvent event) {
    Long debateRoomId = transcriptRepository.findDebateRoomIdByTranscriptId(event.transcriptId())
        .orElse(null);
    if (debateRoomId == null) {
      return;
    }
    long total = transcriptRepository.countByDebateRoomId(debateRoomId);
    long completed = transcriptRepository.countByDebateRoomIdAndStatus(
        debateRoomId, DebateTranscriptStatus.COMPLETED);
    long failed = transcriptRepository.countByDebateRoomIdAndStatus(
        debateRoomId, DebateTranscriptStatus.FAILED);
    // 녹음 실패는 정상적으로 발생하므로 종결 상태로 취급한다. 모든 전사가 종결되고 사용할 수 있는
    // 전사가 하나라도 있으면 평가를 시작한다.
    if (total == 0 || completed == 0 || completed + failed != total
        || finalReportRepository.existsById(debateRoomId)) {
      return;
    }
    // 실제 평가는 AI consumer가 수행하고, 여기서는 durable queue 발행까지만 담당한다.
    // 파이프라인 소요 시간은 결과 수신 시점에 evaluation.pipeline 지표로 기록된다.
    try {
      evaluationRequestPublisher.publishEvaluation(debateRoomId);
    } catch (BusinessException exception) {
      if (exception.errorCode() == ErrorCode.EVALUATION_ALREADY_EXISTS) {
        return;
      }
      if (exception.errorCode() == ErrorCode.EVALUATION_ROOM_DELETED) {
        log.info("Debate evaluation skipped, room deleted: debateRoomId={}", debateRoomId);
        return;
      }
      if (exception.errorCode() == ErrorCode.EVALUATION_INPUT_NOT_READY) {
        // 한쪽 팀의 전사가 모두 실패한 경우 등, 녹음 결과만으로는 평가할 수 없는 방이다.
        log.warn("Debate evaluation skipped: debateRoomId={}, errorCode={}",
            debateRoomId, exception.errorCode());
        return;
      }
      log.error("Debate evaluation publish failed: debateRoomId={}, errorCode={}",
          debateRoomId, exception.errorCode());
    } catch (RuntimeException exception) {
      log.error("Debate evaluation publish failed: debateRoomId={}", debateRoomId, exception);
    }
  }
}
