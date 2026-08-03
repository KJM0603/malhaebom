package com.ssafy.MalhaeBom.evaluation;

import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.debate.domain.DebateTranscriptStatus;
import com.ssafy.MalhaeBom.debate.repository.DebateTranscriptRepository;
import com.ssafy.MalhaeBom.recording.RecordingResultService.TranscriptCompletedEvent;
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
  private final EvaluationExecutionService evaluationExecutionService;

  @Async("evaluationTaskExecutor")
  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
  public void afterTranscriptCompleted(TranscriptCompletedEvent event) {
    Long debateRoomId = transcriptRepository.findDebateRoomIdByTranscriptId(event.transcriptId())
        .orElse(null);
    if (debateRoomId == null) {
      return;
    }
    long total = transcriptRepository.countByDebateRoomId(debateRoomId);
    long completed = transcriptRepository.countByDebateRoomIdAndStatus(
        debateRoomId, DebateTranscriptStatus.COMPLETED);
    if (total == 0 || completed != total || finalReportRepository.existsById(debateRoomId)) {
      return;
    }
    try {
      evaluationExecutionService.execute(debateRoomId);
    } catch (BusinessException exception) {
      if (exception.errorCode() != ErrorCode.EVALUATION_ALREADY_EXISTS) {
        log.error("Debate evaluation failed: debateRoomId={}, errorCode={}",
            debateRoomId, exception.errorCode());
      }
    } catch (RuntimeException exception) {
      log.error("Debate evaluation failed: debateRoomId={}", debateRoomId, exception);
    }
  }
}
