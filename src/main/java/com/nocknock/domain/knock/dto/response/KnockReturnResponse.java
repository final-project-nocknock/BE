package com.nocknock.domain.knock.dto.response;

import com.nocknock.domain.knock.entity.Knock;
import io.swagger.v3.oas.annotations.media.Schema;

public record KnockReturnResponse(
        long knockId,
        long needId,
        long categoryId,
        Knock.Status status,
        @Schema(description = "예산 상한 제안. 제안이 없으면 null", nullable = true)
        BudgetSuggestion budgetSuggestion,
        @Schema(description = "같은 의뢰의 다음 미결정 지원서 ID. 남은 지원서가 없으면 null", nullable = true)
        Long nextKnockId
) {
    public record BudgetSuggestion(String categoryName, int productPrice, int suggestedBudget) {
    }
}
