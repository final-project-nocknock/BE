package com.nocknock.domain.review.service;

import com.nocknock.domain.review.client.GeminiReviewClient;
import com.nocknock.domain.review.dto.CriterionCheck;
import com.nocknock.domain.review.dto.ReviewCandidate;
import com.nocknock.domain.review.dto.ReviewCriterion;
import com.nocknock.domain.review.dto.ReviewPreference;
import com.nocknock.domain.rule.entity.Rule;
import com.nocknock.domain.review.exception.InvalidReviewResponseException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ProductReviewServiceTest {

    private static final String NEED = "등교할 때 입을 숏패딩을 찾아요.";
    private static final List<ReviewCriterion> CRITERIA = List.of();

    private final GeminiReviewClient client = mock(GeminiReviewClient.class);
    private final ProductReviewService service =
            new ProductReviewService(new ReviewCandidateFilter(), client, new ReviewDecisionService());

    @Test
    void changesOnlyFitScoreWhenPreferencesArePresent() {
        var product = new ReviewCandidate(1L, 1L, 198_000, "Coat", List.of("Material: Wool"), "");
        var products = List.of(product);
        var criteria = List.of(new ReviewCriterion(31L, ReviewCriterion.Type.MUST_HAVE, "Cotton"));
        var fail = new CriterionCheck(31L, CriterionCheck.Result.FAIL, "Material: Wool");
        var preferences = List.of(new ReviewPreference(Rule.Type.MEMO, List.of(), "Prefer short coats"));
        when(client.assess(eq(NEED), eq(criteria), eq(products), any()))
                .thenReturn(List.of(new GeminiReviewClient.Assessment(1L, List.of(fail), 85, "Material: Wool")));
        when(client.score(eq(NEED), eq(products), eq(preferences), any()))
                .thenReturn(List.of(new GeminiReviewClient.Assessment(1L, List.of(), 65, "ignored")));

        var baseline = service.review(NEED, 1L, 210_000, criteria, products, Set.of()).products().getFirst();
        var result = service.review(NEED, 1L, 210_000, criteria, products, Set.of(), preferences).products().getFirst();

        assertEquals(65, result.fitScore());
        assertEquals(baseline.checks(), result.checks());
        assertEquals(baseline.passed(), result.passed());
        assertEquals(baseline.reason(), result.reason());
        verify(client).score(eq(NEED), eq(products), eq(preferences), any());
    }

    @Test
    void retriesOnlyTheBatchWithMissingProductResults() {
        var products = LongStream.rangeClosed(1, 21)
                .mapToObj(id -> new ReviewCandidate(id, 1L, 198_000))
                .toList();
        var first = products.subList(0, 20);
        var second = products.subList(20, 21);
        when(client.assess(eq(NEED), eq(CRITERIA), eq(first), any())).thenReturn(assessments(first));
        when(client.assess(eq(NEED), eq(CRITERIA), eq(second), any()))
                .thenReturn(List.of()).thenReturn(assessments(second));

        var result = service.review(NEED, 1L, 210_000, CRITERIA, products, Set.of());

        assertEquals(21, result.products().size());
        verify(client).assess(eq(NEED), eq(CRITERIA), eq(first), any());
        verify(client, times(2)).assess(eq(NEED), eq(CRITERIA), eq(second), any());
    }

    @Test
    void failsAfterInvalidCriterionResultsAreReturnedTwice() {
        var products = List.of(new ReviewCandidate(1L, 1L, 198_000));
        var criteria = List.of(new ReviewCriterion(31L, ReviewCriterion.Type.MUST_HAVE, "물세탁 가능"));
        when(client.assess(eq(NEED), eq(criteria), eq(products), any())).thenReturn(assessments(products));

        assertThrows(InvalidReviewResponseException.class,
                () -> service.review(NEED, 1L, 210_000, criteria, products, Set.of()));
        verify(client, times(2)).assess(eq(NEED), eq(criteria), eq(products), any());
    }

    @Test
    void skipsGeminiWhenNoProductPassesTheCandidateFilter() {
        var products = List.of(new ReviewCandidate(1L, 1L, 198_000));

        var result = service.review(NEED, 1L, 190_000, CRITERIA, products, Set.of());

        assertEquals(1, result.exclusions().size());
        assertEquals(List.of(), result.products());
        verifyNoInteractions(client);
    }

    @Test
    void usesTheVerifiedBudgetForTheReasonWhenNoCriteriaAreSet() {
        var products = List.of(new ReviewCandidate(1L, 1L, 198_000));
        var assessment = new GeminiReviewClient.Assessment(1L, List.of(), 86, "물세탁이 가능합니다.");
        when(client.assess(eq(NEED), eq(CRITERIA), eq(products), any())).thenReturn(List.of(assessment));

        var result = service.review(NEED, 1L, 210_000, CRITERIA, products, Set.of());

        assertEquals("상품 가격이 설정한 예산 이내입니다.", result.products().getFirst().reason());
    }

    private List<GeminiReviewClient.Assessment> assessments(List<ReviewCandidate> products) {
        return products.stream()
                .map(product -> new GeminiReviewClient.Assessment(
                        product.productId(), List.of(), 86, "예산을 충족하는 상품입니다."
                ))
                .toList();
    }
}
