package com.ssafy.MalhaeBom.group.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateGroupRequest(
        @NotBlank(message = "groupName은 필수입니다.")
        @Size(max = 100, message = "groupName은 100자 이하여야 합니다.")
        String groupName,
        @Size(max = 500, message = "groupDescription은 500자 이하여야 합니다.")
        String groupDescription) {
}
