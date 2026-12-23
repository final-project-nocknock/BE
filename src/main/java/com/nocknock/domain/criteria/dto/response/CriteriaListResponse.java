package com.nocknock.domain.criteria.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.List;

@Schema(description = "내 기준 전체 목록")
public record CriteriaListResponse(

        @Schema(description = "저장한 기준 목록. 미저장 품목 제외")
        List<Summary> criteria

) {
    public static CriteriaListResponse from(List<CriteriaResponse> criteria) {
        return new CriteriaListResponse(
                criteria.stream().map(Summary::from).toList()
        );
    }

    @Schema(description = "품목별 기준과 조건 개수")
    public record Summary(
            Long criteriaSetId,
            Long categoryId,
            String categoryName,
            Integer budgetMax,
            List<CriteriaResponse.Item> items,
            Instant updatedAt,
            long mustHaveCount,
            long avoidCount
    ) {
        public static Summary from(CriteriaResponse criteria) {
            long mustHaveCount = criteria.items().stream()
                    .filter(item -> "MUST_HAVE".equals(item.conditionType()))
                    .count();

            return new Summary(
                    criteria.criteriaSetId(),
                    criteria.categoryId(),
                    criteria.categoryName(),
                    criteria.budgetMax(),
                    criteria.items(),
                    criteria.updatedAt(),
                    mustHaveCount,
                    criteria.items().size() - mustHaveCount
            );
        }
    }
}