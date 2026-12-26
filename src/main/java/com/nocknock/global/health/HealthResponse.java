package com.nocknock.global.health;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "서버 상태 확인 결과")
public record HealthResponse(
        @Schema(description = "상태", example = "UP")
        String status
) {
}