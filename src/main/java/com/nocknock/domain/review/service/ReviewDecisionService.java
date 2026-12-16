package com.nocknock.domain.review.service;

import com.nocknock.domain.review.dto.CriterionCheck;
import com.nocknock.domain.review.dto.ProductReviewResult;
import com.nocknock.domain.review.dto.ReviewCriterion;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.nocknock.domain.review.dto.CriterionCheck.Result.FAIL;
import static com.nocknock.domain.review.dto.CriterionCheck.Result.UNKNOWN;

@Service
public class ReviewDecisionService {

    public ProductReviewResult decide(
            long productId,
            List<String> features,
            String description,
            List<ReviewCriterion> criteria,
            List<CriterionCheck> reportedChecks,
            int fitScore,
            String reason
    ) {
        Map<Long, CriterionCheck> checksById = new HashMap<>();
        for (CriterionCheck check : reportedChecks) {
            if (checksById.putIfAbsent(check.criterionId(), check) != null) {
                throw new IllegalArgumentException("중복된 조건 판정이 있습니다.");
            }
        }

        List<CriterionCheck> checks = criteria.stream()
                .map(criterion -> verifyEvidence(checksById.remove(criterion.id()), features, description))
                .toList();
        if (!checksById.isEmpty()) {
            throw new IllegalArgumentException("심사 기준에 없는 조건 판정이 있습니다.");
        }

        boolean passed = checks.stream().noneMatch(check -> check.result() == FAIL);
        return new ProductReviewResult(productId, checks, fitScore, reason, passed);
    }

    private CriterionCheck verifyEvidence(CriterionCheck check, List<String> features, String description) {
        if (check == null || check.result() == null) {
            throw new IllegalArgumentException("조건 판정이 누락되었습니다.");
        }

        String evidence = check.evidence();
        if (check.result() == UNKNOWN || evidence == null || evidence.isBlank()) {
            return new CriterionCheck(check.criterionId(), UNKNOWN, null);
        }

        if (features.contains(evidence) || description.contains(evidence)) {
            return check;
        }
        return new CriterionCheck(check.criterionId(), UNKNOWN, null);
    }
}
