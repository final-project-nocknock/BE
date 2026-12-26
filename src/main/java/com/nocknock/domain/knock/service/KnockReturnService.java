package com.nocknock.domain.knock.service;

import com.nocknock.domain.category.repository.CategoryRepository;
import com.nocknock.domain.knock.dto.response.KnockReturnResponse;
import com.nocknock.domain.knock.dto.response.KnockReturnResponse.BudgetSuggestion;
import com.nocknock.domain.knock.entity.ReturnFeedback;
import com.nocknock.domain.knock.entity.ReturnReason;
import com.nocknock.domain.knock.exception.KnockErrorCode;
import com.nocknock.domain.knock.repository.KnockQueryRepository;
import com.nocknock.domain.knock.repository.KnockRepository;
import com.nocknock.domain.knock.repository.ReturnFeedbackRepository;
import com.nocknock.domain.review.repository.ReviewRequestRepository;
import com.nocknock.domain.rule.service.ReturnRuleService;
import com.nocknock.global.exception.CustomException;
import com.nocknock.global.exception.GlobalErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class KnockReturnService {

    private static final int BUDGET_STEP = 10_000;

    private final KnockRepository knockRepository;
    private final ReviewRequestRepository reviewRequestRepository;
    private final KnockQueryRepository knockQueryRepository;
    private final ReturnFeedbackRepository returnFeedbackRepository;
    private final CategoryRepository categoryRepository;
    private final ReturnRuleService returnRuleService;
    private final Clock clock;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public KnockReturnResponse returnKnock(long userId, long knockId, List<String> reasons,
                                           List<Long> incorrectCriterionIds, String memo) {
        if (knockId <= 0) {
            throw new CustomException(GlobalErrorCode.BAD_REQUEST);
        }

        long needId = knockRepository.findOwnedNeedId(knockId, userId)
                .orElseThrow(() -> new CustomException(KnockErrorCode.KNOCK_NOT_FOUND));
        var need = reviewRequestRepository.findOwnedNeedForUpdate(needId, userId)
                .orElseThrow(() -> new CustomException(KnockErrorCode.KNOCK_NOT_FOUND));
        var knock = knockRepository.findOwnedByIdForUpdate(knockId, userId)
                .orElseThrow(() -> new CustomException(KnockErrorCode.KNOCK_NOT_FOUND));
        if (!"OPEN".equals(need.status())) {
            throw new CustomException(KnockErrorCode.KNOCK_CONFLICT);
        }

        knock.returnToSender(LocalDateTime.now(clock));
        var product = knockQueryRepository.findReturnProduct(knock.getProductId())
                .orElseThrow(() -> new CustomException(GlobalErrorCode.INTERNAL_SERVER_ERROR));
        returnFeedbackRepository.save(new ReturnFeedback(knockId, reasons, incorrectCriterionIds, product.price(), memo));
        returnRuleService.createRules(userId, need.categoryId(), knockId, knock.getProductId(), product.advertiserId(),
                reasons, memo);

        var budgetSuggestion = reasons.contains(ReturnReason.PRICE_TOO_HIGH.name())
                ? suggestBudget(need.categoryId(), product.price())
                : null;
        var nextKnockId = knockQueryRepository.findNextUndecidedKnockId(userId, needId, knockId).orElse(null);
        return new KnockReturnResponse(knockId, needId, need.categoryId(), knock.getStatus(), budgetSuggestion, nextKnockId);
    }

    private BudgetSuggestion suggestBudget(long categoryId, int productPrice) {
        int suggestedBudget = (productPrice - 1) / BUDGET_STEP * BUDGET_STEP;
        if (suggestedBudget == 0) {
            return null;
        }

        var category = categoryRepository.findById(categoryId)
                .orElseThrow(() -> new CustomException(GlobalErrorCode.INTERNAL_SERVER_ERROR));
        return new BudgetSuggestion(category.getName(), productPrice, suggestedBudget);
    }
}
