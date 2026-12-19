package com.nocknock.domain.review.service;

import com.nocknock.domain.knock.entity.Knock;
import com.nocknock.domain.knock.repository.KnockRepository;
import com.nocknock.domain.review.dto.ProductReviewResult;
import com.nocknock.domain.review.dto.ReviewCandidate;
import com.nocknock.domain.review.dto.ReviewCriterion;
import com.nocknock.domain.review.entity.Review;
import com.nocknock.domain.review.exception.ReviewErrorCode;
import com.nocknock.domain.review.repository.ReviewRepository;
import com.nocknock.domain.review.repository.ReviewRequestRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.text.NumberFormat;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ReviewCompletionService {

    private final ReviewRepository reviewRepository;
    private final ReviewRequestRepository requestRepository;
    private final KnockRepository knockRepository;
    private final ReviewResultProcessor resultProcessor;
    private final Clock clock;

    @Transactional
    public void complete(ReviewInputService.ReviewInput input, ProductReviewService.Result result) {
        var need = requestRepository.findOwnedNeedForUpdate(input.needId(), input.userId())
                .orElseThrow(() -> new IllegalStateException("심사의 의뢰 소유자가 일치하지 않습니다."));
        var review = reviewRepository.findByIdForUpdate(input.reviewId())
                .orElseThrow(() -> new IllegalArgumentException("심사를 찾을 수 없습니다."));
        if (review.getStatus() != Review.Status.PROCESSING) {
            throw new IllegalStateException("진행 중인 심사만 완료할 수 있습니다.");
        }
        var snapshot = review.getCriteriaSnapshot();
        if (review.getNeedId() != input.needId() || need.categoryId() != input.categoryId()
                || !snapshot.equals(input.criteriaSnapshot())) {
            throw new IllegalArgumentException("심사 입력이 저장된 심사와 일치하지 않습니다.");
        }
        LocalDateTime completedAt = LocalDateTime.now(clock);
        if (!"OPEN".equals(need.status())) {
            review.fail(ReviewErrorCode.NEED_CLOSED.getMessage(), completedAt);
            return;
        }

        var processed = resultProcessor.process(result);
        var criteriaById = snapshot.criteria().stream()
                .collect(Collectors.toMap(ReviewCriterion::id, Function.identity()));
        var candidatesById = input.products().stream()
                .collect(Collectors.toMap(ReviewCandidate::productId, Function.identity()));
        List<Knock> knocks = new ArrayList<>();

        for (var product : processed.selectedProducts()) {
            var candidate = candidatesById.get(product.productId());
            if (candidate == null || candidate.categoryId() != need.categoryId()
                    || candidate.price() <= 0 || candidate.price() > snapshot.budgetMax()
                    || input.previouslyDeliveredProductIds().contains(product.productId())) {
                throw new IllegalArgumentException("선정 상품이 심사 대상과 일치하지 않습니다.");
            }
            var checks = buildChecks(product, criteriaById, snapshot.budgetMax(), candidate.price());
            knocks.add(new Knock(input.reviewId(), review.getNeedId(), input.userId(), product.productId(), checks,
                    product.fitScore(), product.reason(), knocks.size() + 1));
        }

        review.complete(processed.applicantCount(), processed.passedCount(), processed.knockCount(),
                processed.rejectionCounts(), completedAt);
        if (!knocks.isEmpty()) {
            knockRepository.saveAll(knocks);
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void fail(long reviewId, String message) {
        reviewRepository.findByIdForUpdate(reviewId)
                .filter(review -> review.getStatus() == Review.Status.PROCESSING)
                .ifPresent(review -> review.fail(message, LocalDateTime.now(clock)));
    }

    private List<Map<String, Object>> buildChecks(
            ProductReviewResult product, Map<Long, ReviewCriterion> criteriaById, int budgetMax, int price
    ) {
        List<Map<String, Object>> checks = new ArrayList<>();
        checks.add(Map.of(
                "conditionType", "BUDGET",
                "content", formatBudget(budgetMax),
                "result", "PASS",
                "evidence", formatWon(price)
        ));
        for (var check : product.checks()) {
            var criterion = criteriaById.get(check.criterionId());
            if (criterion == null) {
                throw new IllegalArgumentException("심사 당시 기준에 없는 조건입니다.");
            }
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("criterionId", criterion.id());
            entry.put("conditionType", criterion.type().name());
            entry.put("content", criterion.content());
            entry.put("result", check.result().name());
            entry.put("evidence", check.evidence());
            checks.add(entry);
        }
        return checks;
    }

    private String formatBudget(int amount) {
        if (amount % 10_000 == 0) {
            return amount / 10_000 + "만 원 이하";
        }
        return formatWon(amount) + " 이하";
    }

    private String formatWon(int amount) {
        return NumberFormat.getIntegerInstance(Locale.KOREA).format(amount) + "원";
    }
}
