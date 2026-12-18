package com.nocknock.domain.review.service;

import com.nocknock.domain.knock.entity.Knock;
import com.nocknock.domain.knock.repository.KnockRepository;
import com.nocknock.domain.review.dto.ProductReviewResult;
import com.nocknock.domain.review.dto.ReviewCriterion;
import com.nocknock.domain.review.repository.ReviewRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.NumberFormat;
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
    private final KnockRepository knockRepository;
    private final ReviewResultProcessor resultProcessor;

    @Transactional
    public void complete(long reviewId, long userId, Map<Long, Integer> reviewedPrices, ProductReviewService.Result result) {
        var review = reviewRepository.findByIdForUpdate(reviewId)
                .orElseThrow(() -> new IllegalArgumentException("심사를 찾을 수 없습니다."));
        var snapshot = review.getCriteriaSnapshot();
        var processed = resultProcessor.process(result);
        var criteriaById = snapshot.criteria().stream()
                .collect(Collectors.toMap(ReviewCriterion::id, Function.identity()));
        List<Knock> knocks = new ArrayList<>();

        for (var product : processed.selectedProducts()) {
            Integer price = reviewedPrices.get(product.productId());
            if (price == null || price <= 0 || price > snapshot.budgetMax()) {
                throw new IllegalArgumentException("선정 상품의 심사 가격이 올바르지 않습니다.");
            }
            var checks = buildChecks(product, criteriaById, snapshot.budgetMax(), price);
            knocks.add(new Knock(reviewId, review.getNeedId(), userId, product.productId(), checks,
                    product.fitScore(), product.reason(), knocks.size() + 1));
        }

        review.complete(processed.applicantCount(), processed.passedCount(), processed.knockCount(),
                processed.rejectionCounts(), LocalDateTime.now());
        if (!knocks.isEmpty()) {
            knockRepository.saveAll(knocks);
        }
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
