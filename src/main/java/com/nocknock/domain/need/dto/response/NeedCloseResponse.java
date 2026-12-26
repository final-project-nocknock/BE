package com.nocknock.domain.need.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(description = "의뢰 종료 결과")
public record NeedCloseResponse(
        long needId,
        String status,
        Instant closedAt,
        int expiredKnockCount
) {
}