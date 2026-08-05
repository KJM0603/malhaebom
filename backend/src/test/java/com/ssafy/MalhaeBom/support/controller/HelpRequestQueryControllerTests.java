package com.ssafy.MalhaeBom.support.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.response.PageResponse;
import com.ssafy.MalhaeBom.onboarding.service.OnboardingService;
import com.ssafy.MalhaeBom.support.dto.HelpRequestLogResponse;
import com.ssafy.MalhaeBom.support.service.HelpRequestQueryService;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(HelpRequestQueryController.class)
@AutoConfigureMockMvc(addFilters = false)
class HelpRequestQueryControllerTests {

  @Autowired private MockMvc mockMvc;
  @MockitoBean private HelpRequestQueryService helpRequestQueryService;
  @MockitoBean private CurrentUserIdProvider currentUserIdProvider;
  @MockitoBean private OnboardingService onboardingService;

  @BeforeEach
  void setUp() {
    when(currentUserIdProvider.currentUserId()).thenReturn(10L);
    when(onboardingService.isCompleted(10L)).thenReturn(true);
  }

  @Test
  void returnsPagedHelpRequestLogs() throws Exception {
    when(helpRequestQueryService.getGroupHelpRequests(1L, 0, 10))
        .thenReturn(new PageResponse<HelpRequestLogResponse>(List.of(), 0, 10, 0, 0, true, true));

    mockMvc
        .perform(get("/api/groups/1/help-requests"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.success").value(true))
        .andExpect(jsonPath("$.data.size").value(10));
  }
}
