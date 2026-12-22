package com.nocknock.domain.knock.dto.response;

import com.nocknock.domain.knock.entity.Knock;

public record KnockReturnResponse(
        long knockId,
        long needId,
        long categoryId,
        Knock.Status status,
        BudgetSuggestion budgetSuggestion,
        Long nextKnockId
) {
    public record BudgetSuggestion(String categoryName, int productPrice, int suggestedBudget) {
    }
}
