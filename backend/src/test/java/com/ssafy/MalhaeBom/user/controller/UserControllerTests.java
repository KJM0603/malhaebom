package com.ssafy.MalhaeBom.user.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.onboarding.service.OnboardingService;
import com.ssafy.MalhaeBom.user.dto.ProfileImageUpdateResponse;
import com.ssafy.MalhaeBom.user.dto.WithdrawalResponse;
import com.ssafy.MalhaeBom.user.service.UserService;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(UserController.class)
@AutoConfigureMockMvc(addFilters = false)
class UserControllerTests {

  @Autowired private MockMvc mockMvc;

  @MockitoBean private UserService userService;
  @MockitoBean private CurrentUserIdProvider currentUserIdProvider;
  @MockitoBean private OnboardingService onboardingService;

  @BeforeEach
  void setUp() {
    when(currentUserIdProvider.currentUserId()).thenReturn(1L);
    when(onboardingService.isCompleted(1L)).thenReturn(true);
  }

  @Test
  void updatesProfileImage() throws Exception {
    when(userService.updateProfileImage(any(), any()))
        .thenReturn(new ProfileImageUpdateResponse(1L, 8));

    mockMvc
        .perform(
            patch("/api/users/me/profile")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"profileImageId\":8}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.success").value(true))
        .andExpect(jsonPath("$.data.profileImageId").value(8));
  }

  @Test
  void rejectsProfileImageOutsidePresetRange() throws Exception {
    mockMvc
        .perform(
            patch("/api/users/me/profile")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"profileImageId\":9}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.success").value(false))
        .andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
  }

  @Test
  void withdrawsCurrentAccount() throws Exception {
    LocalDateTime withdrawnAt = LocalDateTime.of(2026, 7, 28, 15, 30);
    when(userService.withdraw(1L)).thenReturn(new WithdrawalResponse(1L, withdrawnAt));

    mockMvc
        .perform(delete("/api/users/me"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.success").value(true))
        .andExpect(jsonPath("$.data.userId").value(1))
        .andExpect(jsonPath("$.data.withdrawnAt").value("2026-07-28T15:30:00"));
  }
}
