package com.ssafy.MalhaeBom.livekit.controller;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.onboarding.service.OnboardingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@WebMvcTest(
    value = LiveKitDevController.class,
    properties = "app.dummy-auth.enabled=false")
@AutoConfigureMockMvc(addFilters = false)
class LiveKitDevControllerDisabledTests {

  @Autowired private ApplicationContext applicationContext;

  @MockitoBean private CurrentUserIdProvider currentUserIdProvider;
  @MockitoBean private OnboardingService onboardingService;

  @BeforeEach
  void setUp() {
    when(currentUserIdProvider.currentUserId()).thenReturn(42L);
    when(onboardingService.isCompleted(anyLong())).thenReturn(true);
  }

  @Test
  void doesNotExposeDevelopmentEndpointWhenDummyAuthIsDisabled() {
    assertThat(applicationContext.getBeansOfType(LiveKitDevController.class)).isEmpty();
  }
}
