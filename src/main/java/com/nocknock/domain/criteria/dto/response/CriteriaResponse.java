package com.nocknock.domain.criteria.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.List;

@Schema(description = "품목별 사용자 기준")
public record CriteriaResponse(

        @Schema(description = "기준 세트 ID")
        Long criteriaSetId,

        @Schema(description = "품목 ID")
        Long categoryId,

        @Schema(description = "품목명")
        String categoryName,

        @Schema(description = "예산 상한. 원 단위")
        Integer budgetMax,

        @Schema(description = "필수 조건, 제외 조건 순으로 정렬한 조건 목록")
        List<Item> items,

        @Schema(description = "최종 수정 시각. UTC")
        Instant updatedAt

) {
    @Schema(description = "저장된 개별 조건")
    public record Item(

            @Schema(description = "조건 ID")
            Long criterionId,

            @Schema(description = "조건 종류")
            String conditionType,

            @Schema(description = "조건 문구")
            String content,

            @Schema(description = "입력 출처")
            String source,

            @Schema(description = "종류별 표시 순서")
            Integer sortOrder

    ) {
    }
}