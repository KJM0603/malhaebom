package com.ssafy.MalhaeBom.debate.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record MediaControlReq(
    @NotBlank
    @Pattern(regexp = "audio|video")
    String mediaType,
    @NotNull Boolean enabled) {}
