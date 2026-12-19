package com.nocknock.domain.auth.dto.response;

import com.nocknock.domain.user.dto.response.UserResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.time.Instant;

@Getter
@AllArgsConstructor
@Schema(description = "가입·로그인 인증 결과")
public class AuthResponse {

    @Schema(description = "인증 토큰 원문")
    private final String accessToken;

    @Schema(description = "인증 방식", example = "Bearer")
    private final String tokenType;

    @Schema(description = "토큰 유효기간(초)", example = "2592000")
    private final long expiresIn;

    @Schema(description = "토큰 만료 시각(UTC)")
    private final Instant expiresAt;

    @Schema(description = "사용자 정보")
    private final UserResponse user;

    public static AuthResponse from(
            AuthTokenResponse token,
            UserResponse user
    ) {
        return new AuthResponse(
                token.getAccessToken(),
                token.getTokenType(),
                token.getExpiresIn(),
                token.getExpiresAt(),
                user
        );
    }
}