package com.ssafy.MalhaeBom.auth.dto;

import jakarta.validation.constraints.NotBlank;

public record KakaoLoginRequest(@NotBlank String authorizationCode) {}
