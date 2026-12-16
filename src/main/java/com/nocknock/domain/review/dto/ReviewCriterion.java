package com.nocknock.domain.review.dto;

public record ReviewCriterion(long id, Type type, String content) {

    public enum Type {
        MUST_HAVE,
        AVOID
    }
}
