package com.ssafy.MalhaeBom.evaluation;

import com.ssafy.MalhaeBom.evaluation.EvaluationAiContract.QueuedEvaluationResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/backend/v1/evaluations")
public class EvaluationController {

  private final EvaluationRequestPublisher publisher;

  public EvaluationController(EvaluationRequestPublisher publisher) {
    this.publisher = publisher;
  }

  /** 평가 요청을 큐에 발행한다. 결과는 AI 처리 후 비동기로 저장된다. */
  @PostMapping("/debate-rooms/{debateRoomId}")
  public ResponseEntity<QueuedEvaluationResponse> evaluate(@PathVariable Long debateRoomId) {
    publisher.publishEvaluation(debateRoomId);
    return ResponseEntity.accepted()
        .body(new QueuedEvaluationResponse(debateRoomId, "QUEUED"));
  }
}
