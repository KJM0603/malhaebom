package com.ssafy.MalhaeBom.livekit.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.livekit.LiveKitProperties;
import com.ssafy.MalhaeBom.livekit.LiveKitTokenService;
import com.ssafy.MalhaeBom.livekit.ParticipantType;
import com.ssafy.MalhaeBom.onboarding.service.OnboardingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(value = LiveKitDevController.class, properties = "app.dummy-auth.enabled=true")
@AutoConfigureMockMvc(addFilters = false)
class LiveKitDevControllerTests {

  private static final String API_SECRET = "test-secret-should-never-be-returned";

  @Autowired private MockMvc mockMvc;

  @MockitoBean private CurrentUserIdProvider currentUserIdProvider;
  @MockitoBean private OnboardingService onboardingService;
  @MockitoBean private LiveKitTokenService liveKitTokenService;
  @MockitoBean private LiveKitProperties liveKitProperties;

  @BeforeEach
  void setUp() {
    when(currentUserIdProvider.currentUserId()).thenReturn(42L);
    when(onboardingService.isCompleted(anyLong())).thenReturn(true);
  }

  @Test
  void issuesParticipantTokenWithCurrentDummyUser() throws Exception {
    when(currentUserIdProvider.currentUserId()).thenReturn(42L);
    when(liveKitTokenService.createJoinToken(1L, 42L, ParticipantType.PARTICIPANT))
        .thenReturn("test-token");
    when(liveKitTokenService.roomName(1L)).thenReturn("malhaebom-debate-1");
    when(liveKitTokenService.identity(42L)).thenReturn("user-42");
    when(liveKitProperties.serverUrl()).thenReturn("ws://localhost:7880");
    when(liveKitProperties.tokenTtlSeconds()).thenReturn(3600L);

    mockMvc
        .perform(
            post("/api/dev/livekit/token")
                .header("X-Dummy-User-Id", "42")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"debateRoomId\":1,\"participantType\":\"PARTICIPANT\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.success").value(true))
        .andExpect(jsonPath("$.data.serverUrl").value("ws://localhost:7880"))
        .andExpect(jsonPath("$.data.token").value("test-token"))
        .andExpect(jsonPath("$.data.roomName").value("malhaebom-debate-1"))
        .andExpect(jsonPath("$.data.identity").value("user-42"))
        .andExpect(jsonPath("$.data.expiresInSeconds").value(3600))
        .andExpect(content().string(not(containsString(API_SECRET))));

    verify(liveKitTokenService).createJoinToken(1L, 42L, ParticipantType.PARTICIPANT);
  }

  @Test
  void issuesSpectatorTokenWithSubscribeOnlyType() throws Exception {
    when(currentUserIdProvider.currentUserId()).thenReturn(7L);
    when(liveKitTokenService.createJoinToken(2L, 7L, ParticipantType.SPECTATOR))
        .thenReturn("spectator-token");
    when(liveKitTokenService.roomName(2L)).thenReturn("malhaebom-debate-2");
    when(liveKitTokenService.identity(7L)).thenReturn("user-7");
    when(liveKitProperties.serverUrl()).thenReturn("ws://localhost:7880");
    when(liveKitProperties.tokenTtlSeconds()).thenReturn(3600L);

    mockMvc
        .perform(
            post("/api/dev/livekit/token")
                .header("X-Dummy-User-Id", "7")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"debateRoomId\":2,\"participantType\":\"SPECTATOR\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.token").value("spectator-token"));

    verify(liveKitTokenService).createJoinToken(2L, 7L, ParticipantType.SPECTATOR);
  }

  @Test
  void rejectsInvalidRequestBeforeIssuingToken() throws Exception {
    mockMvc
        .perform(
            post("/api/dev/livekit/token")
                .header("X-Dummy-User-Id", "42")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"debateRoomId\":0,\"participantType\":\"PARTICIPANT\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.success").value(false));

    verify(liveKitTokenService, org.mockito.Mockito.never())
        .createJoinToken(eq(0L), eq(42L), eq(ParticipantType.PARTICIPANT));
  }

  @Test
  void rejectsUnknownParticipantType() throws Exception {
    mockMvc
        .perform(
            post("/api/dev/livekit/token")
                .header("X-Dummy-User-Id", "42")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"debateRoomId\":1,\"participantType\":\"UNKNOWN\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.success").value(false));
  }
}
