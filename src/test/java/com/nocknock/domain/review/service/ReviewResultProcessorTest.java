package com.nocknock.domain.review.service;

import com.nocknock.domain.review.dto.CriterionCheck;
import com.nocknock.domain.review.dto.ProductReviewResult;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static com.nocknock.domain.review.dto.CriterionCheck.Result.FAIL;
import static com.nocknock.domain.review.dto.CriterionCheck.Result.PASS;
import static com.nocknock.domain.review.dto.CriterionCheck.Result.UNKNOWN;
import static com.nocknock.domain.review.service.ReviewCandidateFilter.ExclusionReason.ALREADY_DELIVERED;
import static com.nocknock.domain.review.service.ReviewCandidateFilter.ExclusionReason.OVER_BUDGET;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ReviewResultProcessorTest {

    private final ReviewResultProcessor processor = new ReviewResultProcessor();

    @Test
    void countsEachFailedCriterionAndKeepsBudgetExclusionsSeparate() {
        var waterWashFail = new CriterionCheck(32L, FAIL, "세탁 방법: 드라이클리닝만 가능");
        var logoFail = new CriterionCheck(41L, FAIL, "로고: 등판 큰 프린트");
        var unknown = new CriterionCheck(31L, UNKNOWN, null);
        var firstRejected = new ProductReviewResult(
                1L, List.of(waterWashFail, logoFail, unknown), 50, "물세탁 불가", false
        );
        var secondRejected = new ProductReviewResult(2L, List.of(logoFail), 60, "큰 로고가 있음", false);
        var passed = new ProductReviewResult(3L, List.of(unknown), 85, "충족을 확인한 조건이 없습니다.", true);
        var exclusions = List.of(
                new ReviewCandidateFilter.Exclusion(4L, OVER_BUDGET),
                new ReviewCandidateFilter.Exclusion(5L, OVER_BUDGET),
                new ReviewCandidateFilter.Exclusion(6L, ALREADY_DELIVERED)
        );

        var result = processor.process(new ProductReviewService.Result(
                6, exclusions, List.of(firstRejected, secondRejected, passed)
        ));

        assertEquals(Map.of("OVER_BUDGET", 2, "32", 1, "41", 2), result.rejectionCounts());
        assertEquals(6, result.applicantCount());
        assertEquals(1, result.passedCount());
        assertEquals(List.of(passed), result.selectedProducts());
    }

    @Test
    void keepsTheTotalPassCountWhenSelectingOnlyTheTopThree() {
        var products = List.of(
                passedProduct(7L, 100, UNKNOWN),
                passedProduct(5L, 85, PASS),
                passedProduct(4L, 85, PASS),
                passedProduct(2L, 90, PASS),
                passedProduct(3L, 80, PASS),
                passedProduct(1L, 99, UNKNOWN),
                passedProduct(6L, 95, UNKNOWN)
        );

        var result = processor.process(new ProductReviewService.Result(7, List.of(), products));

        assertEquals(7, result.passedCount());
        assertEquals(3, result.knockCount());
        assertEquals(List.of(2L, 4L, 5L), result.selectedProducts().stream()
                .map(ProductReviewResult::productId).toList());
        assertEquals(Map.of(), result.rejectionCounts());
    }

    @Test
    void returnsNoSelectedProductsWhenNonePass() {
        var waterWashFail = new CriterionCheck(32L, FAIL, "세탁 방법: 드라이클리닝만 가능");
        var rejected = new ProductReviewResult(1L, List.of(waterWashFail), 60, "물세탁 불가", false);

        var result = processor.process(new ProductReviewService.Result(1, List.of(), List.of(rejected)));

        assertEquals(0, result.passedCount());
        assertEquals(0, result.knockCount());
        assertEquals(List.of(), result.selectedProducts());
        assertEquals(Map.of("32", 1), result.rejectionCounts());
    }

    private ProductReviewResult passedProduct(long id, int score, CriterionCheck.Result verdict) {
        String evidence = verdict == PASS ? "세탁 방법: 찬물 손세탁" : null;
        return new ProductReviewResult(id, List.of(new CriterionCheck(32L, verdict, evidence)),
                score, "상품 정보로 심사했습니다.", true);
    }
}
