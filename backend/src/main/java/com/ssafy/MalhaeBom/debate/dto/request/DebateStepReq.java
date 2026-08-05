package com.ssafy.MalhaeBom.debate.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 발언 순서 한 단계 (steps 배열의 원소)
 */
@Getter
@NoArgsConstructor
public class DebateStepReq {

    @Schema(description = "발언 순서(1부터)", example = "1")
    @NotNull(message = "발언 순서는 필수입니다.")
    @Positive(message = "발언 순서는 양수여야 합니다.")
    private Integer order;

    @Schema(description = "진영", example = "pro", allowableValues = {"pro", "con", "both"})
    @NotBlank(message = "진영은 필수입니다.")
    @Pattern(regexp = "pro|con|both", message = "진영은 pro, con, both 중 하나여야 합니다.")
    private String side;

    @Schema(description = "발언 이름/설명", example = "찬성 입론")
    @NotBlank(message = "발언 이름은 필수입니다.")
    @Size(max = 50, message = "발언 이름은 50자 이하여야 합니다.")
    private String label;

    @Schema(description = "발언 시간(초)", example = "120")
    @NotNull(message = "발언 시간은 필수입니다.")
    @Positive(message = "발언 시간은 양수여야 합니다.")
    private Long seconds;
}
