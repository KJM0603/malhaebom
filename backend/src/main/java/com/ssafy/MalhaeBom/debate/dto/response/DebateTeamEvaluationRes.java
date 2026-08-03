package com.ssafy.MalhaeBom.debate.dto.response;

import com.ssafy.MalhaeBom.debate.domain.DebateRoom;
import com.ssafy.MalhaeBom.student.dto.EvaluationStatus;
import com.ssafy.MalhaeBom.student.dto.StudentTeamEvaluationResponse;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 토론방 단위 팀 평가. 학생 토론 상세와 달리 studentId 없이 조회하므로 교사가 토론방 목록에서 바로 팀 결과를 열 때 쓴다.
 * 팀 평가 항목은 학생 토론 상세와 같은 계약을 유지하기 위해 {@link StudentTeamEvaluationResponse} 를 재사용한다.
 */
public record DebateTeamEvaluationRes(
    Long debateRoomId,
    String roomName,
    String debateTopic,
    String debateType,
    LocalDateTime createdAt,
    LocalDateTime endedAt,
    EvaluationStatus evaluationStatus,
    List<StudentTeamEvaluationResponse> teamEvaluations) {

  public static DebateTeamEvaluationRes of(
      DebateRoom debateRoom,
      EvaluationStatus evaluationStatus,
      List<StudentTeamEvaluationResponse> teamEvaluations) {
    return new DebateTeamEvaluationRes(
        debateRoom.getId(),
        debateRoom.getRoomName(),
        debateRoom.getDebateTopic(),
        debateRoom.getDebateType(),
        debateRoom.getCreatedAt(),
        debateRoom.getEndedAt(),
        evaluationStatus,
        teamEvaluations);
  }
}
