package com.ssafy.MalhaeBom.onboarding.controller;

import com.ssafy.MalhaeBom.auth.CurrentUserIdentityProvider;
import com.ssafy.MalhaeBom.common.response.ApiResponse;
import com.ssafy.MalhaeBom.onboarding.dto.OnboardingRequest;
import com.ssafy.MalhaeBom.onboarding.dto.OnboardingStatusResponse;
import com.ssafy.MalhaeBom.onboarding.service.OnboardingService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/onboarding")
@SecurityRequirement(name = "bearerAuth")
@SecurityRequirement(name = "dummyUser")
public class OnboardingController {

  private final OnboardingService onboardingService;
  private final CurrentUserIdentityProvider currentUserIdentityProvider;

  public OnboardingController(
      OnboardingService onboardingService,
      CurrentUserIdentityProvider currentUserIdentityProvider) {
    this.onboardingService = onboardingService;
    this.currentUserIdentityProvider = currentUserIdentityProvider;
  }

  @GetMapping("/status")
  public ApiResponse<OnboardingStatusResponse> getStatus() {
    return ApiResponse.success(
        onboardingService.getStatus(currentUserIdentityProvider.currentUserIdentity().userId()));
  }

  @PostMapping
  public ApiResponse<OnboardingStatusResponse> complete(
      @Valid @RequestBody OnboardingRequest request) {
    return ApiResponse.success(
        onboardingService.complete(currentUserIdentityProvider.currentUserIdentity(), request));
  }
}
