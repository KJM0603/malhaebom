package com.ssafy.MalhaeBom.onboarding.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.MalhaeBom.auth.CurrentUserIdentity;
import com.ssafy.MalhaeBom.auth.CurrentUserIdentityProvider;
import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.onboarding.dto.OnboardingStatusResponse;
import com.ssafy.MalhaeBom.onboarding.dto.OnboardingStatusRole;
import com.ssafy.MalhaeBom.onboarding.service.OnboardingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(OnboardingController.class)
@AutoConfigureMockMvc(addFilters = false)
class OnboardingControllerTests {

  private static final CurrentUserIdentity CURRENT_USER =
      new CurrentUserIdentity(1L, 9_000_000_001L, "user@example.com");

  @Autowired private MockMvc mockMvc;

  @MockitoBean private OnboardingService onboardingService;
  @MockitoBean private CurrentUserIdentityProvider currentUserIdentityProvider;
  @MockitoBean private CurrentUserIdProvider currentUserIdProvider;

  @BeforeEach
  void setUp() {
    when(currentUserIdentityProvider.currentUserIdentity()).thenReturn(CURRENT_USER);
    when(currentUserIdProvider.currentUserId()).thenReturn(CURRENT_USER.userId());
  }

  @Test
  void returnsIncompleteStatusWithoutCreatingUser() throws Exception {
    when(onboardingService.getStatus(CURRENT_USER.userId()))
        .thenReturn(OnboardingStatusResponse.incomplete());

    mockMvc
        .perform(get("/api/onboarding/status"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.success").value(true))
        .andExpect(jsonPath("$.data.completed").value(false));
  }

  @Test
  void completesOnboardingWithCurrentOAuthIdentity() throws Exception {
    when(onboardingService.complete(any(), any()))
        .thenReturn(new OnboardingStatusResponse(true, "홍길동", 3, OnboardingStatusRole.STUDENT));

    mockMvc
        .perform(
            post("/api/onboarding")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"realName\":\"홍길동\",\"profileImageId\":3,\"role\":\"STUDENT\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.success").value(true))
        .andExpect(jsonPath("$.data.completed").value(true))
        .andExpect(jsonPath("$.data.realName").value("홍길동"));
  }
}
