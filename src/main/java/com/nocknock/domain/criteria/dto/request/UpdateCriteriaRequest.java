package com.nocknock.domain.criteria.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

@Schema(description = "품목별 기준 전체 저장 요청")
public record UpdateCriteriaRequest(

        @NotNull
        @Schema(description = "예산 상한. 원 단위, 1000원 이상",
                example = "210000")
        Integer budgetMax,

        @NotNull
        @Size(max = 10)
        @Schema(description = "조건 전체 목록. 빈 배열이면 모든 조건 삭제")
        List<@NotNull @Valid Item> items

) {
    @Schema(description = "저장할 개별 조건")
    public record Item(

            @NotNull
            @Schema(description = "조건 종류",
                    allowableValues = {"MUST_HAVE", "AVOID"})
            String conditionType,

            @NotNull
            @Schema(description = "앞뒤 공백 제거 후 1~20자",
                    example = "거위털 충전재")
            String content,

            @NotNull
            @Schema(description = "입력 출처",
                    allowableValues = {"CHIP", "CUSTOM"})
            String source,

            @NotNull
            @Schema(description = "같은 종류 안에서 1부터 시작하는 연속 순서",
                    example = "1")
            Integer sortOrder

    ) {
    }
}