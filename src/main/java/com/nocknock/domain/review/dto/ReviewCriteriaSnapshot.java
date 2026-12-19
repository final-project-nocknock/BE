package com.nocknock.domain.review.dto;

import java.util.List;

public record ReviewCriteriaSnapshot(int budgetMax, List<ReviewCriterion> criteria) {

    public ReviewCriteriaSnapshot {
        criteria = List.copyOf(criteria);
    }
}
