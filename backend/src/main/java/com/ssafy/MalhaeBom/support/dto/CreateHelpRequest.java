package com.ssafy.MalhaeBom.support.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateHelpRequest(
    @NotBlank @Size(max = 20) String reason, @Size(max = 255) String etcText) {}
