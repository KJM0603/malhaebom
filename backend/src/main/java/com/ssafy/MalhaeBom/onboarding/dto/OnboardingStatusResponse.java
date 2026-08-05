package com.ssafy.MalhaeBom.onboarding.dto;

public record OnboardingStatusResponse(
    boolean completed, String realName, Integer profileImageId, OnboardingStatusRole role) {

  public static OnboardingStatusResponse incomplete() {
    return new OnboardingStatusResponse(false, null, null, null);
  }
}
