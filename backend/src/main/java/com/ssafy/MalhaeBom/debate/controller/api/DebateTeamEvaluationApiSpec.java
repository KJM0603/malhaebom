package com.ssafy.MalhaeBom.debate.controller.api;

import com.ssafy.MalhaeBom.debate.dto.response.DebateTeamEvaluationRes;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@Tag(name = "DebateRoom API", description = "토론방 API")
@SecurityRequirement(name = "bearerAuth")
@SecurityRequirement(name = "dummyUser")
public interface DebateTeamEvaluationApiSpec {

  @Operation(
      summary = "토론방 팀 평가 조회 API",
      description =
          "토론방 단위 팀 평가를 조회한다. 그룹 소유자(교사)와 그룹 구성원(학생)만 조회할 수 있다. "
              + "평가가 아직 없어도 200 으로 응답하며 진행 상태는 evaluationStatus 로 구분한다.")
  @ApiResponse(useReturnTypeSchema = true)
  @GetMapping("/api/debate-rooms/{debateRoomId}/team-evaluations")
  ResponseEntity<DebateTeamEvaluationRes> readTeamEvaluations(@PathVariable Long debateRoomId);
}
