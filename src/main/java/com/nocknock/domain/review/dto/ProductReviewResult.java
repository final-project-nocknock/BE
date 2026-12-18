package com.nocknock.domain.review.dto;

import java.util.List;

public record ProductReviewResult(
        long productId,
        List<CriterionCheck> checks,
        int fitScore,
        String reason,
        boolean passed
) {
}
