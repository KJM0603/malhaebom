package com.ssafy.MalhaeBom.debate.controller;

import com.ssafy.MalhaeBom.debate.controller.api.DebateTeamEvaluationApiSpec;
import com.ssafy.MalhaeBom.debate.dto.response.DebateTeamEvaluationRes;
import com.ssafy.MalhaeBom.debate.service.DebateTeamEvaluationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class DebateTeamEvaluationController implements DebateTeamEvaluationApiSpec {

  private final DebateTeamEvaluationService debateTeamEvaluationService;

  @Override
  public ResponseEntity<DebateTeamEvaluationRes> readTeamEvaluations(Long debateRoomId) {

    return ResponseEntity.ok(debateTeamEvaluationService.getTeamEvaluations(debateRoomId));
  }
}
