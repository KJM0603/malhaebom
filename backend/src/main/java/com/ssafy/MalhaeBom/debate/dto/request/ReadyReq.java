package com.ssafy.MalhaeBom.debate.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 준비 완료/해제 요청
 */
@Getter
@NoArgsConstructor
public class ReadyReq {

    @Schema(description = "준비 완료 여부")
    @NotNull(message = "ready 값은 필수입니다.")
    private Boolean ready;
}
