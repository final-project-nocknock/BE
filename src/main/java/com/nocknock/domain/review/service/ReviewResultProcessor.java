package com.nocknock.domain.review.service;

import com.nocknock.domain.review.dto.ProductReviewResult;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.nocknock.domain.review.dto.CriterionCheck.Result.FAIL;
import static com.nocknock.domain.review.dto.CriterionCheck.Result.UNKNOWN;
import static com.nocknock.domain.review.service.ReviewCandidateFilter.ExclusionReason.OVER_BUDGET;

@Component
public class ReviewResultProcessor {

    private static final int MAX_KNOCKS = 3;
    private static final Comparator<ProductReviewResult> PRODUCT_ORDER =
            Comparator.comparingLong(ReviewResultProcessor::countUnknownChecks)
                    .thenComparing(Comparator.comparingInt(ProductReviewResult::fitScore).reversed())
                    .thenComparingLong(ProductReviewResult::productId);

    public Result process(ProductReviewService.Result reviewResult) {
        Map<String, Integer> rejectionCounts = new HashMap<>();
        for (var exclusion : reviewResult.exclusions()) {
            if (exclusion.reason() == OVER_BUDGET) {
                rejectionCounts.merge(OVER_BUDGET.name(), 1, Integer::sum);
            }
        }

        for (ProductReviewResult product : reviewResult.products()) {
            for (var check : product.checks()) {
                if (check.result() == FAIL) {
                    rejectionCounts.merge(Long.toString(check.criterionId()), 1, Integer::sum);
                }
            }
        }

        List<ProductReviewResult> passedProducts = reviewResult.products().stream()
                .filter(ProductReviewResult::passed)
                .toList();
        List<ProductReviewResult> selectedProducts = passedProducts.stream()
                .sorted(PRODUCT_ORDER)
                .limit(MAX_KNOCKS)
                .toList();

        return new Result(reviewResult.applicantCount(), passedProducts.size(),
                Map.copyOf(rejectionCounts), selectedProducts);
    }

    private static long countUnknownChecks(ProductReviewResult product) {
        return product.checks().stream()
                .filter(check -> check.result() == UNKNOWN)
                .count();
    }

    public record Result(
            int applicantCount,
            int passedCount,
            Map<String, Integer> rejectionCounts,
            List<ProductReviewResult> selectedProducts
    ) {
        public int knockCount() {
            return selectedProducts.size();
        }
    }
}
