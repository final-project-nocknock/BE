package com.nocknock.domain.auth.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.time.Instant;

@Getter
@AllArgsConstructor
@Schema(description = "인증 토큰 발급 결과")
public class AuthTokenResponse {

    @Schema(description = "발급된 인증 토큰 원문")
    private final String accessToken;

    @Schema(description = "인증 방식", example = "Bearer")
    private final String tokenType;

    @Schema(description = "토큰 유효기간(초)", example = "2592000")
    private final long expiresIn;

    @Schema(description = "토큰 만료 시각(UTC)")
    private final Instant expiresAt;
}