package com.nocknock.domain.need.service;

import com.nocknock.domain.need.dto.response.NeedListResponse;
import com.nocknock.domain.need.dto.response.NeedResponse;
import com.nocknock.domain.need.dto.response.NeedResponse.LatestReview;
import com.nocknock.domain.need.dto.response.NeedResponse.RejectionCount;
import com.nocknock.domain.need.exception.NeedErrorCode;
import com.nocknock.domain.need.repository.NeedQueryRepository;
import com.nocknock.domain.need.repository.NeedQueryRepository.NeedRow;
import com.nocknock.domain.review.dto.ReviewCriteriaSnapshot;
import com.nocknock.domain.review.dto.ReviewCriterion;
import com.nocknock.global.exception.CustomException;
import com.nocknock.global.exception.GlobalErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class NeedQueryService {

    private final NeedQueryRepository needQueryRepository;
    private final ObjectMapper objectMapper;

    public NeedListResponse getOpenNeeds(long userId, String status) {
        if (!"OPEN".equals(status)) {
            throw new CustomException(GlobalErrorCode.BAD_REQUEST);
        }

        return new NeedListResponse(
                needQueryRepository.findOpenNeeds(userId).stream()
                        .map(this::toResponse)
                        .toList()
        );
    }

    public NeedResponse getNeed(long userId, long needId) {
        validateNeedId(needId);

        return needQueryRepository.findOwnedNeed(userId, needId)
                .map(this::toResponse)
                .orElseThrow(() ->
                        new CustomException(NeedErrorCode.NEED_NOT_FOUND)
                );
    }

    private NeedResponse toResponse(NeedRow row) {
        return new NeedResponse(
                row.needId(),
                row.categoryId(),
                row.categoryName(),
                row.content(),
                row.status(),
                row.createdAt(),
                row.closedAt(),
                latestReview(row),
                row.remainingKnockCount()
        );
    }

    private LatestReview latestReview(NeedRow row) {
        if (row.reviewId() == null) {
            return null;
        }

        boolean completed =
                "COMPLETED".equals(row.reviewStatus());

        if (completed &&
                (row.passedCount() == null || row.knockCount() == null)) {
            throw new IllegalStateException(
                    "완료된 심사의 집계 정보가 없습니다."
            );
        }

        Boolean hasPassedProducts = completed
                ? row.passedCount() > 0
                : null;

        List<RejectionCount> rejectionCounts =
                completed && !hasPassedProducts
                        ? rejectionCounts(row)
                        : null;

        return new LatestReview(
                row.reviewId(),
                row.reviewStatus(),
                hasPassedProducts,
                completed ? row.knockCount() : null,
                completed ? row.firstKnockId() : null,
                rejectionCounts,
                row.startedAt(),
                row.completedAt()
        );
    }

    private List<RejectionCount> rejectionCounts(NeedRow row) {
        Map<?, ?> counts = objectMapper.readValue(
                row.rejectionCountsJson(),
                Map.class
        );

        if (counts.isEmpty()) {
            return List.of();
        }

        ReviewCriteriaSnapshot snapshot = objectMapper.readValue(
                row.criteriaSnapshotJson(),
                ReviewCriteriaSnapshot.class
        );

        List<RejectionCount> result = new ArrayList<>();

        Integer budgetCount = count(counts, "OVER_BUDGET");
        if (budgetCount != null) {
            result.add(new RejectionCount(
                    "BUDGET_EXCEEDED",
                    null,
                    formatBudget(snapshot.budgetMax()) + " 초과",
                    budgetCount
            ));
        }

        for (ReviewCriterion criterion : snapshot.criteria()) {
            Integer criterionCount =
                    count(counts, Long.toString(criterion.id()));

            if (criterionCount == null) {
                continue;
            }

            boolean mustHave =
                    criterion.type() == ReviewCriterion.Type.MUST_HAVE;

            result.add(new RejectionCount(
                    mustHave ? "MUST_HAVE_FAILED" : "AVOID_MATCHED",
                    criterion.id(),
                    criterion.content() +
                            (mustHave ? " 불충족" : " 해당"),
                    criterionCount
            ));
        }

        if (result.size() != counts.size()) {
            throw new IllegalStateException(
                    "심사 사본에 없는 탈락 사유가 저장되어 있습니다."
            );
        }

        return List.copyOf(result);
    }

    private Integer count(Map<?, ?> counts, String key) {
        Object value = counts.get(key);

        if (value == null) {
            return null;
        }

        if (!(value instanceof Number number)) {
            throw new IllegalStateException(
                    "탈락 사유의 건수가 숫자가 아닙니다."
            );
        }

        int count = number.intValue();
        if (count < 0) {
            throw new IllegalStateException(
                    "탈락 사유의 건수가 음수입니다."
            );
        }

        return count;
    }

    private String formatBudget(int amount) {
        if (amount % 10_000 == 0) {
            return amount / 10_000 + "만 원";
        }

        return NumberFormat.getIntegerInstance(Locale.KOREA)
                .format(amount) + "원";
    }

    private void validateNeedId(long needId) {
        if (needId <= 0) {
            throw new CustomException(GlobalErrorCode.BAD_REQUEST);
        }
    }
}