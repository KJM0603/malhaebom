package com.ssafy.MalhaeBom.support.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.onboarding.service.OnboardingService;
import com.ssafy.MalhaeBom.support.dto.CreateHelpRequest;
import com.ssafy.MalhaeBom.support.dto.CreateHelpRequestResponse;
import com.ssafy.MalhaeBom.support.service.HelpRequestService;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(HelpRequestController.class)
@AutoConfigureMockMvc(addFilters = false)
class HelpRequestControllerTests {

  @Autowired private MockMvc mockMvc;
  @MockitoBean private HelpRequestService helpRequestService;
  @MockitoBean private CurrentUserIdProvider currentUserIdProvider;
  @MockitoBean private OnboardingService onboardingService;

  @BeforeEach
  void setUp() {
    when(currentUserIdProvider.currentUserId()).thenReturn(20L);
    when(onboardingService.isCompleted(20L)).thenReturn(true);
  }

  @Test
  void createsHelpRequest() throws Exception {
    when(helpRequestService.create(any(Long.class), any(CreateHelpRequest.class)))
        .thenReturn(
            new CreateHelpRequestResponse(
                1L, 7L, 20L, 10L, "OTHER", "도와주세요", LocalDateTime.now()));

    mockMvc
        .perform(
            post("/api/debate-rooms/7/help-requests")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"OTHER\",\"etcText\":\"도와주세요\"}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.success").value(true))
        .andExpect(jsonPath("$.data.targetTeacherUserId").value(10));
  }

  @Test
  void rejectsBlankReason() throws Exception {
    mockMvc
        .perform(
            post("/api/debate-rooms/7/help-requests")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\" \"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.success").value(false));
  }
}
