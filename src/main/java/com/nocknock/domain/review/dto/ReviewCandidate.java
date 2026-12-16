package com.nocknock.domain.review.dto;

import java.util.List;

public record ReviewCandidate(
        long productId,
        long categoryId,
        int price,
        String name,
        List<String> features,
        String description
) {
    public ReviewCandidate(long productId, long categoryId, int price) {
        this(productId, categoryId, price, "", List.of(), "");
    }
}
