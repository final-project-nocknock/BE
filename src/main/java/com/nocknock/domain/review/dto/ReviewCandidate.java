package com.nocknock.domain.review.dto;

import java.util.List;

public record ReviewCandidate(
        long productId,
        long categoryId,
        int price,
        String name,
        List<String> features,
        String description,
        boolean blockedAdvertiser
) {
    public ReviewCandidate(long productId, long categoryId, int price, String name, List<String> features,
                           String description) {
        this(productId, categoryId, price, name, features, description, false);
    }

    public ReviewCandidate(long productId, long categoryId, int price) {
        this(productId, categoryId, price, "", List.of(), "");
    }
}
