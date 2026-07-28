package com.ssafy.MalhaeBom.user.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record ProfileImageUpdateRequest(
    @NotNull(message = "profileImageId는 필수입니다.")
        @Min(value = 1, message = "profileImageId는 1 이상이어야 합니다.")
        @Max(value = 8, message = "profileImageId는 8 이하여야 합니다.")
        Integer profileImageId) {}
