package com.ssafy.MalhaeBom.onboarding.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record OnboardingRequest(
        @NotBlank @Size(max = 255) String realName,
        @NotNull @Min(1) @Max(8) Integer profileImageId,
        @NotNull OnboardingRole role,
        @Size(min = 5, max = 5) String teacherInviteCode) {}
