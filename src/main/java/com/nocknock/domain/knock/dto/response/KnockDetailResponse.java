package com.nocknock.domain.knock.dto.response;

import com.nocknock.domain.knock.entity.Knock;

import java.util.List;

public record KnockDetailResponse(
        long knockId, long needId, long reviewId, Knock.Status status, ProductDetail product, List<Check> checks
) {

    public record ProductDetail(
            String name, String advertiserName, int price, String color, String imageUrl, List<Feature> features
    ) {
    }

    public record Feature(String name, String value) {
    }

    public record Check(String conditionType, String content, String result, String evidence) {
    }
}
