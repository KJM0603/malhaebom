package com.ssafy.MalhaeBom.debate.service;

import com.ssafy.MalhaeBom.config.RedisCacheConfig;
import com.ssafy.MalhaeBom.report.repository.AiReportCriterionRepository;
import com.ssafy.MalhaeBom.report.repository.TeamReportRepository;
import com.ssafy.MalhaeBom.student.dto.StudentTeamEvaluationResponse;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;

/**
 * 팀 리포트와 기준별 평가를 응답 형태로 조립한다. 평가가 완료된 방의 결과만 캐싱한다. 리포트 엔티티에는
 * 변경 메서드가 없고 삭제 경로도 없으며 재평가는 final_report 존재 검사로 막히므로, 완료된 결과는 바뀌지
 * 않아 무효화가 필요 없다. 다만 이 불변성은 DB 제약이 아니라 애플리케이션 가드와 단일 컨슈머 직렬화에
 * 기대고 있으므로, 평가 결과를 고쳐 쓰는 경로가 생기면 여기 캐시도 함께 무효화해야 한다.
 *
 * <p>완료 전 결과를 캐싱하면 화면이 조용히 반쪽 결과로 굳으므로, 완료 여부는 결과 모양으로 추정하지 않고
 * 호출자가 판정한 상태를 받아 조건으로 쓴다. DebateTeamEvaluationService 안에 두면 같은 빈 내부 호출이
 * 캐시 프록시를 우회하므로 별도 빈으로 분리했다.
 */
@Component
@RequiredArgsConstructor
public class TeamEvaluationAssembler {

  private final TeamReportRepository teamReportRepository;
  private final AiReportCriterionRepository aiReportCriterionRepository;

  /**
   * 한 토론방의 팀 리포트와 기준별 평가. AFF 가 NEG 보다 먼저 온다. 빈 결과를 캐싱하지 않는 것은 완료
   * 판정과 리포트 조회 사이에 결과가 사라지는 예외 상황에서도 빈 화면이 굳지 않게 하는 2차 방어다.
   */
  @Cacheable(
      cacheNames = RedisCacheConfig.TEAM_EVALUATIONS,
      key = "#debateRoomId",
      condition = "#evaluationCompleted",
      unless = "#result.isEmpty()")
  public List<StudentTeamEvaluationResponse> teamEvaluationsOf(
      Long debateRoomId, boolean evaluationCompleted) {
    return teamReportRepository.findAllByReportDebateRoomIdOrderBySideAsc(debateRoomId).stream()
        .map(
            report ->
                StudentTeamEvaluationResponse.from(
                    report,
                    aiReportCriterionRepository.findAllByReportIdOrderByCriterionCodeAsc(
                        report.getReportId())))
        .toList();
  }
}
