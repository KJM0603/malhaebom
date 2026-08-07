package com.ssafy.MalhaeBom.debate.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.config.RedisCacheConfig;
import com.ssafy.MalhaeBom.report.domain.TeamReport;
import com.ssafy.MalhaeBom.report.repository.AiReportCriterionRepository;
import com.ssafy.MalhaeBom.report.repository.TeamReportRepository;
import com.ssafy.MalhaeBom.student.dto.StudentTeamEvaluationResponse;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 팀 평가 캐시의 조건 검증. Redis 없이 인메모리 캐시로 @Cacheable 의 condition/unless 만 확인한다. 평가가
 * 완료되기 전 결과는 캐싱하지 않아야 화면이 반쪽 결과로 굳지 않는다.
 */
class TeamEvaluationAssemblerCachingTests {

  private static final Long ROOM_ID = 300L;
  private static final boolean COMPLETED = true;
  private static final boolean NOT_COMPLETED = false;

  @Test
  void cachesCompletedTeamEvaluationsAndSkipsRepositoryOnSecondCall() {
    try (AnnotationConfigApplicationContext context = context()) {
      TeamReportRepository teamReportRepository = context.getBean(TeamReportRepository.class);
      TeamEvaluationAssembler assembler = context.getBean(TeamEvaluationAssembler.class);
      List<TeamReport> reports = List.of(teamReport(31L, "찬성 팀", "AFF"));
      when(teamReportRepository.findAllByReportDebateRoomIdOrderBySideAsc(ROOM_ID))
          .thenReturn(reports);

      List<StudentTeamEvaluationResponse> first = assembler.teamEvaluationsOf(ROOM_ID, COMPLETED);
      List<StudentTeamEvaluationResponse> second = assembler.teamEvaluationsOf(ROOM_ID, COMPLETED);

      assertThat(first).hasSize(1);
      assertThat(second).isEqualTo(first);
      verify(teamReportRepository, times(1)).findAllByReportDebateRoomIdOrderBySideAsc(ROOM_ID);
    }
  }

  /** 평가가 끝나기 전 일부만 저장된 결과가 캐시에 굳으면 화면이 반쪽으로 고정되므로 캐싱하지 않는다. */
  @Test
  void doesNotCachePartialTeamEvaluationsWhileEvaluationIsNotCompleted() {
    try (AnnotationConfigApplicationContext context = context()) {
      TeamReportRepository teamReportRepository = context.getBean(TeamReportRepository.class);
      TeamEvaluationAssembler assembler = context.getBean(TeamEvaluationAssembler.class);
      List<TeamReport> onlyAff = List.of(teamReport(31L, "찬성 팀", "AFF"));
      List<TeamReport> bothSides =
          List.of(teamReport(31L, "찬성 팀", "AFF"), teamReport(32L, "반대 팀", "NEG"));
      when(teamReportRepository.findAllByReportDebateRoomIdOrderBySideAsc(ROOM_ID))
          .thenReturn(onlyAff)
          .thenReturn(bothSides);

      assertThat(assembler.teamEvaluationsOf(ROOM_ID, NOT_COMPLETED)).hasSize(1);
      assertThat(assembler.teamEvaluationsOf(ROOM_ID, COMPLETED)).hasSize(2);

      verify(teamReportRepository, times(2)).findAllByReportDebateRoomIdOrderBySideAsc(ROOM_ID);
    }
  }

  @Test
  void doesNotCacheEmptyTeamEvaluations() {
    try (AnnotationConfigApplicationContext context = context()) {
      TeamReportRepository teamReportRepository = context.getBean(TeamReportRepository.class);
      TeamEvaluationAssembler assembler = context.getBean(TeamEvaluationAssembler.class);
      List<TeamReport> reports = List.of(teamReport(31L, "찬성 팀", "AFF"));
      when(teamReportRepository.findAllByReportDebateRoomIdOrderBySideAsc(ROOM_ID))
          .thenReturn(List.of())
          .thenReturn(reports);

      assertThat(assembler.teamEvaluationsOf(ROOM_ID, COMPLETED)).isEmpty();
      assertThat(assembler.teamEvaluationsOf(ROOM_ID, COMPLETED)).hasSize(1);

      verify(teamReportRepository, times(2)).findAllByReportDebateRoomIdOrderBySideAsc(ROOM_ID);
    }
  }

  private AnnotationConfigApplicationContext context() {
    return new AnnotationConfigApplicationContext(CacheTestConfig.class);
  }

  private TeamReport teamReport(Long reportId, String teamName, String side) {
    TeamReport report = mock(TeamReport.class);
    when(report.getReportId()).thenReturn(reportId);
    when(report.getTeamName()).thenReturn(teamName);
    when(report.getSide()).thenReturn(side);
    return report;
  }

  @Configuration
  @EnableCaching
  static class CacheTestConfig {

    @Bean
    CacheManager cacheManager() {
      return new ConcurrentMapCacheManager(RedisCacheConfig.TEAM_EVALUATIONS);
    }

    @Bean
    TeamReportRepository teamReportRepository() {
      return mock(TeamReportRepository.class);
    }

    @Bean
    AiReportCriterionRepository aiReportCriterionRepository() {
      AiReportCriterionRepository repository = mock(AiReportCriterionRepository.class);
      when(repository.findAllByReportIdOrderByCriterionCodeAsc(31L)).thenReturn(List.of());
      when(repository.findAllByReportIdOrderByCriterionCodeAsc(32L)).thenReturn(List.of());
      return repository;
    }

    @Bean
    TeamEvaluationAssembler teamEvaluationAssembler(
        TeamReportRepository teamReportRepository,
        AiReportCriterionRepository aiReportCriterionRepository) {
      return new TeamEvaluationAssembler(teamReportRepository, aiReportCriterionRepository);
    }
  }
}
