package com.ssafy.MalhaeBom.onboarding.dto;

public record OnboardingStatusResponse(
        boolean completed,
        String realName,
        Integer profileImageId,
        OnboardingStatusRole role) {}
