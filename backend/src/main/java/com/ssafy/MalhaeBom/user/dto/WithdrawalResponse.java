package com.ssafy.MalhaeBom.user.dto;

import java.time.LocalDateTime;

public record WithdrawalResponse(Long userId, LocalDateTime withdrawnAt) {}
