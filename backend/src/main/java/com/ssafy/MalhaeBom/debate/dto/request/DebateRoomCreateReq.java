package com.ssafy.MalhaeBom.debate.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 토론방 생성 요청 DTO. 방 메타(roomName/debateTopic/debateType/groupId)는 RDB에, 나머지 설정
 * (participantCount/steps/준비시간)은 Redis 세션에 저장된다.
 */
@Getter
@NoArgsConstructor
public class DebateRoomCreateReq {

    @Schema(description = "방 제목", example = "4반 1조")
    @NotBlank(message = "방 제목은 필수입니다.")
    @Size(max = 100, message = "방 제목은 100자 이내여야 합니다.")
    private String roomName;

    @Schema(description = "토론 주제(논제)", example = "교실에서 일회용품을 금지해야 한다")
    @NotBlank(message = "토론 주제는 필수입니다.")
    @Size(max = 500, message = "토론 주제는 500자 이내여야 합니다.")
    private String debateTopic;

    @Schema(description = "토론 종류", example = "minsa")
    @NotBlank(message = "토론 종류는 필수입니다.")
    @Size(max = 30, message = "토론 종류는 30자 이내여야 합니다.")
    private String debateType;

    @Schema(description = "그룹 식별 번호", example = "1")
    @NotNull(message = "그룹 식별 번호는 필수입니다.")
    private Long groupId;

    @Schema(description = "총 인원(2~8)", example = "4")
    @NotNull(message = "총 인원은 필수입니다.")
    @Min(value = 2, message = "총 인원은 2명 이상이어야 합니다.")
    @Max(value = 8, message = "총 인원은 8명 이하여야 합니다.")
    private Integer participantCount;

    @Schema(description = "발언 순서 목록")
    @NotEmpty(message = "발언 순서는 하나 이상이어야 합니다.")
    @Valid
    private List<DebateStepReq> steps;

    @Schema(description = "사이사이 준비시간 사용 여부", example = "true")
    @NotNull(message = "사이사이 준비시간 사용 여부는 필수입니다.")
    private Boolean prepBetweenEnabled;

    @Schema(description = "사이사이 준비시간(초)", example = "10")
    @NotNull(message = "사이사이 준비시간은 필수입니다.")
    @Positive(message = "사이사이 준비시간은 양수여야 합니다.")
    private Long prepBetweenSeconds;

    @Schema(description = "최종 발언 전 준비시간 사용 여부", example = "true")
    @NotNull(message = "최종 발언 전 준비시간 사용 여부는 필수입니다.")
    private Boolean prepFinalEnabled;

    @Schema(description = "최종 발언 전 준비시간(초)", example = "30")
    @NotNull(message = "최종 발언 전 준비시간은 필수입니다.")
    @Positive(message = "최종 발언 전 준비시간은 양수여야 합니다.")
    private Long prepFinalSeconds;
}
