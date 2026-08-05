package com.ssafy.MalhaeBom.debate.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.debate.dto.response.DebateTeamEvaluationRes;
import com.ssafy.MalhaeBom.debate.service.DebateTeamEvaluationService;
import com.ssafy.MalhaeBom.onboarding.service.OnboardingService;
import com.ssafy.MalhaeBom.student.dto.EvaluationStatus;
import com.ssafy.MalhaeBom.student.dto.StudentEvaluationResponse;
import com.ssafy.MalhaeBom.student.dto.StudentTeamEvaluationResponse;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(DebateTeamEvaluationController.class)
@AutoConfigureMockMvc(addFilters = false)
class DebateTeamEvaluationControllerTests {

  @Autowired private MockMvc mockMvc;
  @MockitoBean private DebateTeamEvaluationService debateTeamEvaluationService;
  @MockitoBean private CurrentUserIdProvider currentUserIdProvider;
  @MockitoBean private OnboardingService onboardingService;

  @BeforeEach
  void setUp() {
    when(currentUserIdProvider.currentUserId()).thenReturn(10L);
    when(onboardingService.isCompleted(10L)).thenReturn(true);
  }

  @Test
  void returnsDebateRoomTeamEvaluations() throws Exception {
    when(debateTeamEvaluationService.getTeamEvaluations(300L))
        .thenReturn(
            new DebateTeamEvaluationRes(
                300L,
                "스마트폰 사용 토론",
                "학교에서 스마트폰 사용을 허용해야 한다",
                "의회식",
                LocalDateTime.of(2026, 7, 22, 13, 0),
                LocalDateTime.of(2026, 7, 22, 13, 30),
                EvaluationStatus.COMPLETED,
                List.of(
                    new StudentTeamEvaluationResponse(
                        31L,
                        "찬성 팀",
                        "AFF",
                        "단계적 방안을 제시했습니다.",
                        "반대 측 우려를 먼저 요약해 보세요.",
                        List.of(
                            new StudentEvaluationResponse.CriterionResponse(
                                301L, "T1", "잘함", "핵심 주장을 유지했습니다.", "사례를 보강해 보세요."))))));

    mockMvc
        .perform(get("/api/debate-rooms/300/team-evaluations"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.success").value(true))
        .andExpect(jsonPath("$.data.debateRoomId").value(300))
        .andExpect(jsonPath("$.data.evaluationStatus").value("COMPLETED"))
        .andExpect(jsonPath("$.data.teamEvaluations[0].side").value("AFF"))
        .andExpect(jsonPath("$.data.teamEvaluations[0].criteria[0].criterionCode").value("T1"));
  }

  /** 평가가 아직 없어도 200 으로 응답하고 진행 상태만 알린다. */
  @Test
  void returnsInProgressStatusWithoutTeamEvaluations() throws Exception {
    when(debateTeamEvaluationService.getTeamEvaluations(300L))
        .thenReturn(
            new DebateTeamEvaluationRes(
                300L,
                "스마트폰 사용 토론",
                "학교에서 스마트폰 사용을 허용해야 한다",
                "의회식",
                LocalDateTime.of(2026, 7, 22, 13, 0),
                LocalDateTime.of(2026, 7, 22, 13, 30),
                EvaluationStatus.IN_PROGRESS,
                List.of()));

    mockMvc
        .perform(get("/api/debate-rooms/300/team-evaluations"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.evaluationStatus").value("IN_PROGRESS"))
        .andExpect(jsonPath("$.data.teamEvaluations").isEmpty());
  }
}
