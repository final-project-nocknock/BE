package com.nocknock.domain.review.dto;

public record CriterionCheck(long criterionId, Result result, String evidence) {

    public enum Result {
        PASS,
        FAIL,
        UNKNOWN
    }
}
