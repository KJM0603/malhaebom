package com.ssafy.MalhaeBom.group.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record JoinGroupRequest(
        @NotBlank(message = "inviteCode는 필수입니다.")
        @Size(max = 20, message = "inviteCode는 20자 이하여야 합니다.")
        String inviteCode) {
}
