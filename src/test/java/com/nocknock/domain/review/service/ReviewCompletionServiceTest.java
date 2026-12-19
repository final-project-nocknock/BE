package com.nocknock.domain.review.service;

import com.nocknock.domain.knock.entity.Knock;
import com.nocknock.domain.knock.repository.KnockRepository;
import com.nocknock.domain.review.dto.CriterionCheck;
import com.nocknock.domain.review.dto.ProductReviewResult;
import com.nocknock.domain.review.dto.ReviewCriteriaSnapshot;
import com.nocknock.domain.review.dto.ReviewCriterion;
import com.nocknock.domain.review.entity.Review;
import com.nocknock.domain.review.repository.ReviewRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static com.nocknock.domain.review.dto.CriterionCheck.Result.PASS;
import static com.nocknock.domain.review.dto.CriterionCheck.Result.UNKNOWN;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@SpringJUnitConfig(ReviewCompletionServiceTest.Config.class)
class ReviewCompletionServiceTest {

    private static final long REVIEW_ID = 11L;
    private static final long USER_ID = 7L;
    private static final ReviewCriterion WASHING =
            new ReviewCriterion(32L, ReviewCriterion.Type.MUST_HAVE, "물세탁 가능");

    @Autowired
    private ReviewCompletionService service;

    @Autowired
    private ReviewRepository reviewRepository;

    @Autowired
    private KnockRepository knockRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private final SimpleTransactionStatus transaction = new SimpleTransactionStatus();

    @BeforeEach
    void setUp() {
        reset(reviewRepository, knockRepository, transactionManager);
        when(transactionManager.getTransaction(any())).thenReturn(transaction);
    }

    @Test
    void completesTheReviewAndCreatesOrderedKnocksUsingTheStartingCriteria() {
        var startingCriteria = new ArrayList<>(List.of(WASHING));
        var review = new Review(1L, new ReviewCriteriaSnapshot(210_000, startingCriteria), LocalDateTime.now());
        startingCriteria.clear();
        when(reviewRepository.findByIdForUpdate(REVIEW_ID)).thenReturn(Optional.of(review));
        var result = new ProductReviewService.Result(5, List.of(
                new ReviewCandidateFilter.Exclusion(8L, ReviewCandidateFilter.ExclusionReason.OVER_BUDGET)
        ), List.of(passedProduct(4L, 80, PASS), passedProduct(2L, 95, UNKNOWN),
                passedProduct(5L, 70, UNKNOWN), passedProduct(1L, 90, PASS)));

        service.complete(REVIEW_ID, USER_ID, Map.of(1L, 198_000, 2L, 168_000, 4L, 210_000), result);

        assertEquals(Review.Status.COMPLETED, review.getStatus());
        assertEquals(5, review.getApplicantCount());
        assertEquals(4, review.getPassedCount());
        assertEquals(3, review.getKnockCount());
        assertEquals(Map.of("OVER_BUDGET", 1), review.getRejectionCounts());
        assertEquals(new ReviewCriteriaSnapshot(210_000, List.of(WASHING)), review.getCriteriaSnapshot());
        assertNotNull(review.getCompletedAt());

        ArgumentCaptor<List<Knock>> captor = ArgumentCaptor.captor();
        verify(knockRepository).saveAll(captor.capture());
        List<Knock> knocks = captor.getValue();
        assertEquals(List.of(1L, 4L, 2L), knocks.stream().map(Knock::getProductId).toList());
        assertEquals(List.of(1, 2, 3), knocks.stream().map(Knock::getSortOrder).toList());
        var first = knocks.getFirst();
        assertEquals(REVIEW_ID, first.getReviewId());
        assertEquals(1L, first.getNeedId());
        assertEquals(USER_ID, first.getUserId());
        assertEquals(Knock.Status.WAITING, first.getStatus());
        assertEquals(90, first.getFitScore());
        assertEquals("상품 정보로 심사했습니다.", first.getRecommendationReason());
        assertEquals(Map.of("conditionType", "BUDGET", "content", "21만 원 이하",
                "result", "PASS", "evidence", "198,000원"), first.getChecks().getFirst());
        assertEquals(Map.of("criterionId", 32L, "conditionType", "MUST_HAVE", "content", "물세탁 가능",
                "result", "PASS", "evidence", "세탁 방법: 찬물 손세탁"), first.getChecks().get(1));
        var unknown = knocks.getLast().getChecks().get(1);
        assertEquals("UNKNOWN", unknown.get("result"));
        assertNull(unknown.get("evidence"));
        verify(transactionManager).commit(transaction);
    }

    @Test
    void completesWithoutCreatingKnocksWhenNoProductsPass() {
        var review = pendingReview();

        service.complete(REVIEW_ID, USER_ID, Map.of(), new ProductReviewService.Result(0, List.of(), List.of()));

        assertEquals(Review.Status.COMPLETED, review.getStatus());
        assertEquals(0, review.getPassedCount());
        assertEquals(0, review.getKnockCount());
        verifyNoInteractions(knockRepository);
        verify(transactionManager).commit(transaction);
    }

    @Test
    void rollsBackTheTransactionWhenSavingKnocksFails() {
        pendingReview();
        when(knockRepository.saveAll(any())).thenThrow(new DataIntegrityViolationException("지원서 중복"));
        var result = new ProductReviewService.Result(1, List.of(), List.of(passedProduct(1L, 90, PASS)));

        assertThrows(DataIntegrityViolationException.class,
                () -> service.complete(REVIEW_ID, USER_ID, Map.of(1L, 198_000), result));

        verify(transactionManager).rollback(transaction);
        verify(transactionManager, never()).commit(any());
    }

    @Test
    void rejectsASecondCompletionForTheSameReview() {
        pendingReview();
        var result = new ProductReviewService.Result(0, List.of(), List.of());
        service.complete(REVIEW_ID, USER_ID, Map.of(), result);

        assertThrows(IllegalStateException.class, () -> service.complete(REVIEW_ID, USER_ID, Map.of(), result));

        verifyNoInteractions(knockRepository);
        verify(transactionManager).commit(transaction);
        verify(transactionManager).rollback(transaction);
    }

    private Review pendingReview() {
        var review = new Review(1L, new ReviewCriteriaSnapshot(210_000, List.of(WASHING)), LocalDateTime.now());
        when(reviewRepository.findByIdForUpdate(REVIEW_ID)).thenReturn(Optional.of(review));
        return review;
    }

    private ProductReviewResult passedProduct(long id, int score, CriterionCheck.Result verdict) {
        String evidence = verdict == PASS ? "세탁 방법: 찬물 손세탁" : null;
        return new ProductReviewResult(id, List.of(new CriterionCheck(WASHING.id(), verdict, evidence)),
                score, "상품 정보로 심사했습니다.", true);
    }

    @TestConfiguration(proxyBeanMethods = false)
    @EnableTransactionManagement
    @Import({ReviewCompletionService.class, ReviewResultProcessor.class})
    static class Config {

        @Bean
        ReviewRepository reviewRepository() {
            return mock(ReviewRepository.class);
        }

        @Bean
        KnockRepository knockRepository() {
            return mock(KnockRepository.class);
        }

        @Bean
        PlatformTransactionManager transactionManager() {
            return mock(PlatformTransactionManager.class);
        }
    }
}
