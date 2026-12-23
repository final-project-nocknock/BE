package com.nocknock.domain.review.service;

import com.nocknock.domain.review.client.GeminiReviewClient;
import com.nocknock.domain.review.dto.ProductReviewResult;
import com.nocknock.domain.review.dto.ReviewCandidate;
import com.nocknock.domain.review.dto.ReviewCriterion;
import com.nocknock.domain.review.dto.ReviewPreference;
import com.nocknock.domain.review.exception.InvalidReviewResponseException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@Slf4j
@RequiredArgsConstructor
public class ProductReviewService {

    private static final int BATCH_SIZE = 20;
    private static final Duration REVIEW_TIMEOUT = Duration.ofSeconds(60);

    private final ReviewCandidateFilter candidateFilter;
    private final GeminiReviewClient geminiClient;
    private final ReviewDecisionService decisionService;

    public Result review(
            String needContent,
            long categoryId,
            int budgetMax,
            List<ReviewCriterion> criteria,
            List<ReviewCandidate> products,
            Set<Long> previouslyDeliveredProductIds
    ) {
        return review(needContent, categoryId, budgetMax, criteria, products, previouslyDeliveredProductIds, List.of());
    }

    public Result review(
            String needContent, long categoryId, int budgetMax, List<ReviewCriterion> criteria,
            List<ReviewCandidate> products, Set<Long> previouslyDeliveredProductIds, List<ReviewPreference> preferences
    ) {
        long startedAt = System.nanoTime();
        var filtered = candidateFilter.filter(products, categoryId, budgetMax, previouslyDeliveredProductIds);
        List<ReviewCandidate> candidates = filtered.candidates();
        List<ProductReviewResult> results = new ArrayList<>();

        for (int start = 0; start < candidates.size(); start += BATCH_SIZE) {
            var batch = candidates.subList(start, Math.min(start + BATCH_SIZE, candidates.size()));
            List<ProductReviewResult> batchResults;
            try {
                batchResults = assessBatch(needContent, criteria, batch, startedAt);
            } catch (InvalidReviewResponseException e) {
                batchResults = assessBatch(needContent, criteria, batch, startedAt);
            }
            results.addAll(batchResults);
        }

        remainingTime(startedAt);
        if (!preferences.isEmpty()) {
            applyOptionalPreferenceScores(needContent, candidates, results, preferences, startedAt);
        }
        return new Result(filtered.applicantCount(), filtered.exclusions(), List.copyOf(results));
    }

    private void applyOptionalPreferenceScores(
            String needContent, List<ReviewCandidate> candidates, List<ProductReviewResult> results,
            List<ReviewPreference> preferences, long startedAt
    ) {
        for (int start = 0; start < candidates.size(); start += BATCH_SIZE) {
            int end = Math.min(start + BATCH_SIZE, candidates.size());
            var batch = candidates.subList(start, end);
            var reviewed = results.subList(start, end);
            try {
                List<ProductReviewResult> rescored;
                try {
                    rescored = applyPreferenceScores(needContent, batch, reviewed, preferences, startedAt);
                } catch (InvalidReviewResponseException e) {
                    rescored = applyPreferenceScores(needContent, batch, reviewed, preferences, startedAt);
                }
                Collections.copy(reviewed, rescored);
            } catch (InvalidReviewResponseException | IllegalStateException e) {
                log.warn("상품 적합도 점수 보정에 실패해 기존 점수를 사용합니다. errorType={}",
                        e.getClass().getSimpleName());
                if (Thread.currentThread().isInterrupted() || System.nanoTime() - startedAt >= REVIEW_TIMEOUT.toNanos()) {
                    return;
                }
            }
        }
    }

    private List<ProductReviewResult> applyPreferenceScores(
            String needContent, List<ReviewCandidate> batch, List<ProductReviewResult> reviewed,
            List<ReviewPreference> preferences, long startedAt
    ) {
        Map<Long, Integer> scores = new HashMap<>();
        for (var score : geminiClient.score(needContent, batch, preferences, remainingTime(startedAt))) {
            if (scores.putIfAbsent(score.productId(), score.fitScore()) != null) {
                throw new InvalidReviewResponseException("Duplicate product score");
            }
        }
        if (scores.size() != batch.size() || reviewed.stream().anyMatch(result -> !scores.containsKey(result.productId()))) {
            throw new InvalidReviewResponseException("Product scores do not match the review batch");
        }
        return reviewed.stream().map(result -> new ProductReviewResult(result.productId(), result.checks(),
                scores.get(result.productId()), result.reason(), result.passed())).toList();
    }

    private List<ProductReviewResult> assessBatch(
            String needContent,
            List<ReviewCriterion> criteria,
            List<ReviewCandidate> batch,
            long startedAt
    ) {
        Map<Long, GeminiReviewClient.Assessment> assessments = new HashMap<>();
        for (var assessment : geminiClient.assess(needContent, criteria, batch, remainingTime(startedAt))) {
            if (assessments.putIfAbsent(assessment.productId(), assessment) != null) {
                throw new InvalidReviewResponseException("중복된 상품 판정이 있습니다.");
            }
        }

        List<ProductReviewResult> results = new ArrayList<>();
        for (ReviewCandidate product : batch) {
            var assessment = assessments.remove(product.productId());
            if (assessment == null) {
                throw new InvalidReviewResponseException("상품 판정이 누락되었습니다.");
            }
            try {
                String reason = criteria.isEmpty() ? "상품 가격이 설정한 예산 이내입니다." : assessment.reason();
                results.add(decisionService.decide(product.productId(), product.features(), product.description(),
                        criteria, assessment.checks(), assessment.fitScore(), reason));
            } catch (IllegalArgumentException e) {
                throw new InvalidReviewResponseException(e.getMessage());
            }
        }
        if (!assessments.isEmpty()) {
            throw new InvalidReviewResponseException("후보에 없는 상품 판정이 있습니다.");
        }
        return results;
    }

    private Duration remainingTime(long startedAt) {
        Duration remaining = REVIEW_TIMEOUT.minusNanos(System.nanoTime() - startedAt);
        if (remaining.isNegative() || remaining.isZero()) {
            throw new IllegalStateException("상품 심사 제한 시간을 초과했습니다.");
        }
        return remaining;
    }

    public record Result(
            int applicantCount,
            List<ReviewCandidateFilter.Exclusion> exclusions,
            List<ProductReviewResult> products
    ) {
    }
}
