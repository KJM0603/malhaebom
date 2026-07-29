package com.ssafy.MalhaeBom.auth.dto;

public record TokenResponse(
    String accessToken,
    String refreshToken,
    String tokenType,
    long expiresIn,
    String role,
    boolean onboardingCompleted,
    String suggestedName) {}
