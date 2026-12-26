package com.nocknock.domain.review.service;

import com.nocknock.domain.knock.repository.KnockRepository;
import com.nocknock.domain.review.client.GeminiReviewClient;
import com.nocknock.domain.review.dto.CriterionCheck;
import com.nocknock.domain.review.dto.ReviewCandidate;
import com.nocknock.domain.review.dto.ReviewCriteriaSnapshot;
import com.nocknock.domain.review.dto.ReviewCriterion;
import com.nocknock.domain.review.entity.Review;
import com.nocknock.domain.review.exception.ReviewErrorCode;
import com.nocknock.domain.review.repository.ReviewInputRepository;
import com.nocknock.domain.review.repository.ReviewRepository;
import com.nocknock.global.exception.CustomException;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static com.nocknock.domain.review.dto.CriterionCheck.Result.PASS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ReviewInputServiceTest {

    private final ReviewRepository reviewRepository = mock(ReviewRepository.class);
    private final ReviewInputRepository inputRepository = mock(ReviewInputRepository.class);
    private final KnockRepository knockRepository = mock(KnockRepository.class);
    private final GeminiReviewClient geminiClient = mock(GeminiReviewClient.class);
    private final ReviewInputService inputService = new ReviewInputService(
            reviewRepository, inputRepository, knockRepository
    );
    private final ProductReviewService reviewService = new ProductReviewService(
            new ReviewCandidateFilter(), geminiClient, new ReviewDecisionService()
    );

    @Test
    void usesSavedCriteriaAndPassesOnlyEligibleProductsToGemini() {
        String content = "등교할 때 입을 숏패딩을 찾아요.";
        var criterion = new ReviewCriterion(30L, ReviewCriterion.Type.MUST_HAVE, "물세탁 가능");
        var snapshot = new ReviewCriteriaSnapshot(210_000, List.of(criterion));
        var delivered = new ReviewCandidate(1L, 7L, 168_000);
        var overBudget = new ReviewCandidate(2L, 7L, 219_000);
        var eligible = new ReviewCandidate(3L, 7L, 198_000, "하프문 후드 다운",
                List.of("세탁 방법: 찬물 손세탁"), "");
        var blocked = new ReviewCandidate(4L, 7L, 190_000, "차단 광고주 상품", List.of(), "", true);
        when(reviewRepository.findById(10L)).thenReturn(Optional.of(
                new Review(20L, snapshot, LocalDateTime.of(2026, 12, 19, 12, 0))
        ));
        when(inputRepository.findNeed(20L)).thenReturn(Optional.of(
                new ReviewInputRepository.NeedInput(5L, 7L, content, "OPEN")
        ));
        when(inputRepository.findProducts(7L, 5L)).thenReturn(List.of(delivered, overBudget, eligible, blocked));
        when(knockRepository.findDeliveredProductIds(5L)).thenReturn(Set.of(1L));
        when(geminiClient.assess(eq(content), eq(List.of(criterion)), eq(List.of(eligible)), any()))
                .thenReturn(List.of(new GeminiReviewClient.Assessment(3L, List.of(
                        new CriterionCheck(30L, PASS, eligible.features().getFirst())
                ), 90, "찬물로 손세탁할 수 있습니다.")));

        var input = inputService.load(10L);
        var result = review(input);

        assertEquals(10L, input.reviewId());
        assertEquals(20L, input.needId());
        assertEquals(5L, input.userId());
        assertEquals(snapshot, input.criteriaSnapshot());
        assertEquals(4, result.applicantCount());
        assertEquals(new ReviewCandidateFilter.Exclusion(4L, ReviewCandidateFilter.ExclusionReason.BLOCKED_ADVERTISER),
                result.exclusions().getLast());
        assertEquals(3L, result.products().getFirst().productId());
        verify(geminiClient).assess(eq(content), eq(List.of(criterion)), eq(List.of(eligible)), any());
    }

    @Test
    void loadsEmptyInputForCategoryWithoutProducts() {
        when(reviewRepository.findById(10L)).thenReturn(Optional.of(
                new Review(20L, new ReviewCriteriaSnapshot(210_000, List.of()), LocalDateTime.of(2026, 12, 19, 12, 0))
        ));
        when(inputRepository.findNeed(20L)).thenReturn(Optional.of(
                new ReviewInputRepository.NeedInput(5L, 8L, "독서등을 찾아요.", "OPEN")
        ));
        when(inputRepository.findProducts(8L, 5L)).thenReturn(List.of());
        when(knockRepository.findDeliveredProductIds(5L)).thenReturn(Set.of());

        var result = review(inputService.load(10L));

        assertEquals(0, result.applicantCount());
        assertEquals(List.of(), result.products());
        verifyNoInteractions(geminiClient);
    }

    @Test
    void doesNotLoadProductsWhenNeedHasAlreadyClosed() {
        when(reviewRepository.findById(10L)).thenReturn(Optional.of(
                new Review(20L, new ReviewCriteriaSnapshot(210_000, List.of()), LocalDateTime.of(2026, 12, 19, 12, 0))
        ));
        when(inputRepository.findNeed(20L)).thenReturn(Optional.of(
                new ReviewInputRepository.NeedInput(5L, 8L, "독서등을 찾아요.", "CLOSED")
        ));

        var exception = assertThrows(CustomException.class, () -> inputService.load(10L));

        assertEquals(ReviewErrorCode.NEED_CLOSED, exception.getErrorCode());
        verify(inputRepository, never()).findProducts(8L, 5L);
        verifyNoInteractions(knockRepository);
    }

    private ProductReviewService.Result review(ReviewInputService.ReviewInput input) {
        return reviewService.review(input.needContent(), input.categoryId(), input.criteriaSnapshot().budgetMax(),
                input.criteriaSnapshot().criteria(), input.products(), input.previouslyDeliveredProductIds());
    }
}
