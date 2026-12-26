package com.nocknock.domain.review.service;

import com.nocknock.domain.review.dto.ReviewCandidate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Component
public class ReviewCandidateFilter {

    public Result filter(
            List<ReviewCandidate> products,
            long categoryId,
            int budgetMax,
            Set<Long> previouslyDeliveredProductIds
    ) {
        List<ReviewCandidate> candidates = new ArrayList<>();
        List<Exclusion> exclusions = new ArrayList<>();
        int applicantCount = 0;

        for (ReviewCandidate product : products) {
            if (product.categoryId() != categoryId) {
                continue;
            }

            applicantCount++;
            if (previouslyDeliveredProductIds.contains(product.productId())) {
                exclusions.add(new Exclusion(product.productId(), ExclusionReason.ALREADY_DELIVERED));
            } else if (product.blockedAdvertiser()) {
                exclusions.add(new Exclusion(product.productId(), ExclusionReason.BLOCKED_ADVERTISER));
            } else if (product.price() > budgetMax) {
                exclusions.add(new Exclusion(product.productId(), ExclusionReason.OVER_BUDGET));
            } else {
                candidates.add(product);
            }
        }

        return new Result(applicantCount, List.copyOf(candidates), List.copyOf(exclusions));
    }

    public record Result(int applicantCount, List<ReviewCandidate> candidates, List<Exclusion> exclusions) {
    }

    public record Exclusion(long productId, ExclusionReason reason) {
    }

    public enum ExclusionReason {
        ALREADY_DELIVERED,
        BLOCKED_ADVERTISER,
        OVER_BUDGET
    }
}
