package com.ssafy.MalhaeBom.notification.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.response.PageResponse;
import com.ssafy.MalhaeBom.notification.dto.NotificationResponse;
import com.ssafy.MalhaeBom.notification.dto.UnreadNotificationCountResponse;
import com.ssafy.MalhaeBom.notification.service.NotificationService;
import com.ssafy.MalhaeBom.notification.service.NotificationStreamService;
import com.ssafy.MalhaeBom.onboarding.service.OnboardingService;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(NotificationController.class)
@AutoConfigureMockMvc(addFilters = false)
class NotificationControllerTests {

  @Autowired private MockMvc mockMvc;
  @MockitoBean private NotificationService notificationService;
  @MockitoBean private NotificationStreamService notificationStreamService;
  @MockitoBean private CurrentUserIdProvider currentUserIdProvider;
  @MockitoBean private OnboardingService onboardingService;

  @BeforeEach
  void setUp() {
    when(currentUserIdProvider.currentUserId()).thenReturn(10L);
    when(onboardingService.isCompleted(10L)).thenReturn(true);
  }

  @Test
  void returnsNotificationsAndUnreadCount() throws Exception {
    NotificationResponse notification =
        new NotificationResponse(1L, "HELP_REQUEST", 2L, "호출", false, LocalDateTime.now());
    when(notificationService.getNotifications(0, 20))
        .thenReturn(new PageResponse<>(List.of(notification), 0, 20, 1, 1, true, true));
    when(notificationService.getUnreadCount()).thenReturn(new UnreadNotificationCountResponse(1));

    mockMvc
        .perform(get("/api/notifications"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.content[0].type").value("HELP_REQUEST"));
    mockMvc
        .perform(get("/api/notifications/unread-count"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.count").value(1));
  }

  @Test
  void marksNotificationRead() throws Exception {
    when(notificationService.markRead(1L))
        .thenReturn(
            new NotificationResponse(1L, "HELP_REQUEST", 2L, "호출", true, LocalDateTime.now()));

    mockMvc
        .perform(patch("/api/notifications/1/read"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.read").value(true));
  }
}
