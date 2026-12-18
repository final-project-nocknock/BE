package com.nocknock.domain.review.service;

import com.nocknock.domain.review.client.GeminiReviewClient;
import com.nocknock.domain.review.dto.CriterionCheck;
import com.nocknock.domain.review.dto.ProductReviewResult;
import com.nocknock.domain.review.dto.ReviewCandidate;
import com.nocknock.domain.review.dto.ReviewCriterion;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import static com.nocknock.domain.review.dto.CriterionCheck.Result.FAIL;
import static com.nocknock.domain.review.dto.CriterionCheck.Result.PASS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProductReviewScenarioTest {

    private static final String NEED = "등교할 때 입을 숏패딩을 찾아요.";
    private static final long FILLING = 31L;
    private static final long WASHING = 32L;
    private static final long LOGO = 41L;
    private static final List<ReviewCriterion> CRITERIA = List.of(
            new ReviewCriterion(FILLING, ReviewCriterion.Type.MUST_HAVE, "거위털 충전재"),
            new ReviewCriterion(WASHING, ReviewCriterion.Type.MUST_HAVE, "물세탁 가능"),
            new ReviewCriterion(LOGO, ReviewCriterion.Type.AVOID, "큰 로고")
    );

    private final JsonMapper mapper = JsonMapper.builder().build();

    @Test
    void matchesScenarioAWithFixedAssessments() throws IOException {
        List<ReviewCandidate> products = loadProducts();
        List<ReviewCandidate> expectedCandidates = products.subList(0, 7);
        GeminiReviewClient client = mock(GeminiReviewClient.class);
        when(client.assess(eq(NEED), eq(CRITERIA), eq(expectedCandidates), any()))
                .thenReturn(expectedCandidates.stream().map(this::fixedAssessment).toList());

        assertScenarioA(review(client, products));
        verify(client).assess(eq(NEED), eq(CRITERIA), eq(expectedCandidates), any());
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "RUN_GEMINI_REVIEW_TEST", matches = "true")
    void matchesScenarioAWithLiveGemini() throws IOException {
        String key = System.getenv("GEMINI_API_KEY");
        assertTrue(key != null && !key.isBlank(), "GEMINI_API_KEY를 테스트 실행 설정에 입력하세요.");
        String model = System.getenv().getOrDefault("GEMINI_REVIEW_MODEL", GeminiReviewClient.DEFAULT_MODEL);
        GeminiReviewClient client = new GeminiReviewClient(mapper, key, model);
        List<ReviewCandidate> products = loadProducts();

        long startedAt = System.nanoTime();
        var result = review(client, products);
        long elapsedMillis = Duration.ofNanos(System.nanoTime() - startedAt).toMillis();

        System.out.printf("Gemini 응답 포함 심사 %d ms, 통과 ID %s%n", elapsedMillis, passedIds(result));
        assertScenarioA(result);
    }

    private List<ReviewCandidate> loadProducts() throws IOException {
        try (var stream = Objects.requireNonNull(getClass().getResourceAsStream("/review/scenario-a-products.json"))) {
            return List.of(mapper.readValue(stream, ReviewCandidate[].class));
        }
    }

    private ProductReviewService.Result review(GeminiReviewClient client, List<ReviewCandidate> products) {
        var service = new ProductReviewService(new ReviewCandidateFilter(), client, new ReviewDecisionService());
        return service.review(NEED, 1L, 210_000, CRITERIA, products, Set.of());
    }

    private GeminiReviewClient.Assessment fixedAssessment(ReviewCandidate product) {
        long id = product.productId();
        var checks = List.of(
                new CriterionCheck(FILLING, PASS, product.features().get(0)),
                new CriterionCheck(WASHING, Set.of(3L, 4L, 5L).contains(id) ? FAIL : PASS, product.features().get(7)),
                new CriterionCheck(LOGO, Set.of(6L, 7L).contains(id) ? FAIL : PASS, product.features().get(3))
        );
        return new GeminiReviewClient.Assessment(id, checks, 86, "상품 특징에서 조건별 근거를 확인했습니다.");
    }

    private void assertScenarioA(ProductReviewService.Result result) {
        assertEquals(12, result.applicantCount());
        assertEquals(7, result.products().size());
        assertTrue(result.exclusions().stream()
                .allMatch(exclusion -> exclusion.reason() == ReviewCandidateFilter.ExclusionReason.OVER_BUDGET));
        assertEquals(List.of(8L, 9L, 10L, 11L, 12L), result.exclusions().stream()
                .map(ReviewCandidateFilter.Exclusion::productId).toList());
        assertEquals(List.of(1L, 2L), passedIds(result));
        assertEquals(List.of(3L, 4L, 5L), failedIds(result, WASHING));
        assertEquals(List.of(6L, 7L), failedIds(result, LOGO));
        assertTrue(failedIds(result, FILLING).isEmpty());
    }

    private List<Long> passedIds(ProductReviewService.Result result) {
        return result.products().stream().filter(ProductReviewResult::passed)
                .map(ProductReviewResult::productId).toList();
    }

    private List<Long> failedIds(ProductReviewService.Result result, long criterionId) {
        return result.products().stream()
                .filter(product -> product.checks().stream()
                        .anyMatch(check -> check.criterionId() == criterionId && check.result() == FAIL))
                .map(ProductReviewResult::productId).toList();
    }
}
