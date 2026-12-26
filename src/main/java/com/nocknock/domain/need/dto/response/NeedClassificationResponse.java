package com.nocknock.domain.need.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "품목 판별 결과")
public record NeedClassificationResponse(

        @Schema(description = "지원 품목 판별 여부")
        boolean supported,

        @Schema(description = "판별한 품목. 미지원이면 null")
        CategorySummary category,

        @Schema(description = "해당 사용자의 품목 기준 저장 여부")
        boolean hasCriteria,

        @Schema(description = "해당 사용자의 기존 열린 의뢰 ID")
        Long existingOpenNeedId,

        @Schema(
                description = "판별 방식",
                allowableValues = {"LLM", "KEYWORD"}
        )
        String classificationMethod

) {
    @Schema(description = "판별한 품목 정보")
    public record CategorySummary(
            long categoryId,
            String name
    ) {
    }
}