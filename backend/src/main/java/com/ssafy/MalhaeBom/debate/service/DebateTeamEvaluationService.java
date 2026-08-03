package com.ssafy.MalhaeBom.debate.service;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.debate.domain.DebateRoom;
import com.ssafy.MalhaeBom.debate.domain.DebateTranscriptStatus;
import com.ssafy.MalhaeBom.debate.dto.response.DebateTeamEvaluationRes;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateTranscriptRepository;
import com.ssafy.MalhaeBom.report.repository.AiReportCriterionRepository;
import com.ssafy.MalhaeBom.report.repository.FinalReportRepository;
import com.ssafy.MalhaeBom.report.repository.TeamReportRepository;
import com.ssafy.MalhaeBom.student.dto.EvaluationStatus;
import com.ssafy.MalhaeBom.student.dto.StudentTeamEvaluationResponse;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 토론방 단위 팀 평가 조회. 팀 평가 조립과 평가 상태 파생은 학생 토론 상세 조회와 같아야 하므로 이 서비스가 단일 기준을 갖고
 * 학생 이력 조회에서도 재사용한다.
 */
@Service
@RequiredArgsConstructor
public class DebateTeamEvaluationService {

  private final CurrentUserIdProvider currentUserIdProvider;
  private final DebateRoomAccessService debateRoomAccessService;
  private final DebateRoomRepository debateRoomRepository;
  private final DebateTranscriptRepository debateTranscriptRepository;
  private final TeamReportRepository teamReportRepository;
  private final AiReportCriterionRepository aiReportCriterionRepository;
  private final FinalReportRepository finalReportRepository;

  /**
   * 평가가 아직 없어도 200 으로 응답하고 진행 상태는 evaluationStatus 로 알린다. 화면이 재조회 여부를 스스로 판단할 수
   * 있어야 하므로 IN_PROGRESS/FAILED 를 오류로 바꾸지 않는다.
   */
  @Transactional(readOnly = true)
  public DebateTeamEvaluationRes getTeamEvaluations(Long debateRoomId) {
    DebateRoom debateRoom = findDebateRoom(debateRoomId);
    requireAccess(debateRoomId);

    return DebateTeamEvaluationRes.of(
        debateRoom, evaluationStatusOf(debateRoom), teamEvaluationsOf(debateRoomId));
  }

  /** 한 토론방의 팀 리포트와 기준별 평가. AFF 가 NEG 보다 먼저 온다. */
  public List<StudentTeamEvaluationResponse> teamEvaluationsOf(Long debateRoomId) {
    return teamReportRepository.findAllByReportDebateRoomIdOrderBySideAsc(debateRoomId).stream()
        .map(
            report ->
                StudentTeamEvaluationResponse.from(
                    report,
                    aiReportCriterionRepository.findAllByReportIdOrderByCriterionCodeAsc(
                        report.getReportId())))
        .toList();
  }

  /**
   * 평가 상태 컬럼이 따로 없으므로 파생한다. 팀/개인 리포트는 final_report 와 한 트랜잭션에서 저장되므로 final_report 를
   * 완료 마커로 쓴다. 평가는 방의 전사가 모두 COMPLETED 여야 트리거되니, 실패한 전사가 있으면 재전사 전까지 리포트가 생기지
   * 않는다.
   */
  public EvaluationStatus evaluationStatusOf(DebateRoom debateRoom) {
    Long debateRoomId = debateRoom.getId();
    if (finalReportRepository.existsById(debateRoomId)) {
      return EvaluationStatus.COMPLETED;
    }
    long failedTranscripts =
        debateTranscriptRepository.countByDebateRoomIdAndStatus(
            debateRoomId, DebateTranscriptStatus.FAILED);
    if (failedTranscripts > 0) {
      return EvaluationStatus.FAILED;
    }
    return debateRoom.getEndedAt() == null
        ? EvaluationStatus.NOT_STARTED
        : EvaluationStatus.IN_PROGRESS;
  }

  /** 삭제된 방은 없는 것으로 취급한다. 권한 검사보다 먼저 확인해 없는 방은 항상 404 로 응답한다. */
  private DebateRoom findDebateRoom(Long debateRoomId) {
    return debateRoomRepository
        .findById(debateRoomId)
        .filter(debateRoom -> debateRoom.getDeletedAt() == null)
        .orElseThrow(() -> new BusinessException(ErrorCode.DEBATE_ROOM_NOT_FOUND));
  }

  /**
   * 토론방 실시간 채널과 같은 접근 기준(그룹 소유 교사 또는 그룹 구성원)을 쓴다. 참여자와 관전자 구분은 Redis 세션에만 있고
   * TTL 이 지나면 남지 않으므로, 종료된 방의 결과 조회를 그 구분에 의존하게 만들지 않는다.
   */
  private void requireAccess(Long debateRoomId) {
    if (!debateRoomAccessService.canAccess(debateRoomId, currentUserIdProvider.currentUserId())) {
      throw new BusinessException(ErrorCode.FORBIDDEN);
    }
  }
}
