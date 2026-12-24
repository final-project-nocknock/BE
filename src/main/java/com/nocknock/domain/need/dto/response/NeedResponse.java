package com.nocknock.domain.need.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.Map;

@Schema(description = "접수된 의뢰와 최초 심사")
public record NeedResponse(
        long needId,
        long categoryId,
        String categoryName,
        String content,
        String status,
        Instant createdAt,
        Instant closedAt,
        LatestReview latestReview,
        int remainingKnockCount
) {
    @Schema(description = "최초 심사 접수 정보. 아직 결정되지 않은 결과는 null")
    public record LatestReview(
            long reviewId,
            String status,
            Boolean hasPassedProducts,
            Integer knockCount,
            Long firstKnockId,
            Map<String, Integer> rejectionCounts,
            Instant startedAt,
            Instant completedAt
    ) {
    }
}