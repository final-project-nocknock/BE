package com.nocknock.domain.review.service;

import com.nocknock.domain.review.dto.ReviewCandidate;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static com.nocknock.domain.review.service.ReviewCandidateFilter.ExclusionReason.ALREADY_DELIVERED;
import static com.nocknock.domain.review.service.ReviewCandidateFilter.ExclusionReason.OVER_BUDGET;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ReviewCandidateFilterTest {

    private final ReviewCandidateFilter filter = new ReviewCandidateFilter();

    @Test
    void keepsProductsWithinBudgetInTheRequestedCategory() {
        ReviewCandidate underBudget = new ReviewCandidate(1L, 1L, 198_000);
        ReviewCandidate atBudget = new ReviewCandidate(2L, 1L, 210_000);
        ReviewCandidate overBudget = new ReviewCandidate(3L, 1L, 210_001);
        ReviewCandidate otherCategory = new ReviewCandidate(4L, 2L, 168_000);

        var result = filter.filter(
                List.of(underBudget, atBudget, overBudget, otherCategory),
                1L, 210_000, Set.of()
        );

        assertEquals(3, result.applicantCount());
        assertEquals(List.of(underBudget, atBudget), result.candidates());
        assertEquals(List.of(new ReviewCandidateFilter.Exclusion(3L, OVER_BUDGET)), result.exclusions());
    }

    @Test
    void excludesPreviouslyDeliveredProductsBeforeCheckingTheirPrice() {
        ReviewCandidate halfmoonDown = new ReviewCandidate(1L, 1L, 198_000);
        ReviewCandidate ribStandDown = new ReviewCandidate(2L, 1L, 168_000);
        List<ReviewCandidate> products = List.of(halfmoonDown, ribStandDown);

        var result = filter.filter(products, 1L, 190_000, Set.of(1L));
        var resultWithoutDeliveryHistory = filter.filter(products, 1L, 210_000, Set.of());

        assertEquals(2, result.applicantCount());
        assertEquals(List.of(ribStandDown), result.candidates());
        assertEquals(List.of(new ReviewCandidateFilter.Exclusion(1L, ALREADY_DELIVERED)), result.exclusions());
        assertEquals(products, resultWithoutDeliveryHistory.candidates());
    }

    @Test
    void returnsAnEmptyResultWhenTheCategoryHasNoProducts() {
        var result = filter.filter(List.of(new ReviewCandidate(1L, 1L, 198_000)), 2L, 210_000, Set.of());

        assertEquals(0, result.applicantCount());
        assertEquals(List.of(), result.candidates());
        assertEquals(List.of(), result.exclusions());
    }
}
