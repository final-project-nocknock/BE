package com.nocknock.domain.review.service;

import com.nocknock.domain.review.dto.CriterionCheck;
import com.nocknock.domain.review.dto.ProductReviewResult;
import com.nocknock.domain.review.dto.ReviewCriterion;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.nocknock.domain.review.dto.CriterionCheck.Result.FAIL;
import static com.nocknock.domain.review.dto.CriterionCheck.Result.PASS;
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

        List<CriterionCheck> checks = new ArrayList<>();
        boolean verdictChanged = false;
        for (ReviewCriterion criterion : criteria) {
            CriterionCheck reported = checksById.remove(criterion.id());
            CriterionCheck verified = verifyEvidence(reported, features, description);
            verdictChanged |= reported.result() != verified.result();
            checks.add(verified);
        }
        if (!checksById.isEmpty()) {
            throw new IllegalArgumentException("심사 기준에 없는 조건 판정이 있습니다.");
        }

        boolean passed = checks.stream().noneMatch(check -> check.result() == FAIL);
        boolean allUnknown = !checks.isEmpty() && checks.stream().allMatch(check -> check.result() == UNKNOWN);
        String verifiedReason = verdictChanged || allUnknown ? reasonFromVerifiedChecks(checks) : reason;
        return new ProductReviewResult(productId, List.copyOf(checks), fitScore, verifiedReason, passed);
    }

    private String reasonFromVerifiedChecks(List<CriterionCheck> checks) {
        List<String> evidence = checks.stream()
                .filter(check -> check.result() == PASS)
                .map(CriterionCheck::evidence)
                .distinct()
                .toList();
        if (evidence.isEmpty()) {
            return "상품 정보에서 충족을 확인한 조건이 없습니다.";
        }
        return "조건에 맞는 상품 정보는 다음과 같습니다. " + String.join(" / ", evidence);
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
