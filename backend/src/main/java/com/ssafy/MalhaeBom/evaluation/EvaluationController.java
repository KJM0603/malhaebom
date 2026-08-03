package com.ssafy.MalhaeBom.evaluation;

import com.ssafy.MalhaeBom.evaluation.EvaluationAiContract.ExecutionResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/backend/v1/evaluations")
public class EvaluationController {

  private final EvaluationExecutionService service;

  public EvaluationController(EvaluationExecutionService service) {
    this.service = service;
  }

  @PostMapping("/debate-rooms/{debateRoomId}")
  public ResponseEntity<ExecutionResponse> evaluate(@PathVariable Long debateRoomId) {
    return ResponseEntity.ok(service.execute(debateRoomId));
  }
}
