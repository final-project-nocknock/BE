package com.nocknock.domain.need.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.List;

@Schema(description = "의뢰 및 최신 심사 정보")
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
    @Schema(description = "최신 심사 정보")
    public record LatestReview(
            long reviewId,
            String status,
            Boolean hasPassedProducts,
            Integer knockCount,
            Long firstKnockId,
            List<RejectionCount> rejectionCounts,
            Instant startedAt,
            Instant completedAt
    ) {
    }

    @Schema(description = "심사 당시 기준에 따른 탈락 이유별 건수")
    public record RejectionCount(
            String reason,
            Long criterionId,
            String label,
            int count
    ) {
    }
}