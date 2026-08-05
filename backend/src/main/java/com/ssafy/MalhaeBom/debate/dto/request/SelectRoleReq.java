package com.ssafy.MalhaeBom.debate.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 발언 순서 선택 요청
 */
@Getter
@NoArgsConstructor
public class SelectRoleReq {

    @Schema(description = "선택할 발언 순서(step order)", example = "1")
    @NotNull(message = "발언 순서는 필수입니다.")
    private Integer stepOrder;

    @Schema(description = "선택할 진영", example = "pro", allowableValues = {"pro", "con"})
    private String side;
}
