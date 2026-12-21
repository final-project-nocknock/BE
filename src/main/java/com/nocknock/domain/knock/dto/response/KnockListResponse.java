package com.nocknock.domain.knock.dto.response;

import java.util.List;

public record KnockListResponse(int totalCount, List<KnockSummary> knocks) {

    public KnockListResponse {
        knocks = List.copyOf(knocks);
    }

    public record KnockSummary(long knockId, long needId, long reviewId, ProductSummary product) {
    }

    public record ProductSummary(String name, String advertiserName, int price, String imageUrl) {
    }
}
