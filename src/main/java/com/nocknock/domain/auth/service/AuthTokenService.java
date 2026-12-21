package com.nocknock.domain.auth.service;

import com.nocknock.domain.auth.dto.response.AuthTokenResponse;
import com.nocknock.domain.auth.entity.AuthToken;
import com.nocknock.domain.auth.repository.AuthTokenRepository;
import com.nocknock.domain.user.entity.User;
import com.nocknock.security.token.TokenProvider;
import com.nocknock.global.exception.CustomException;
import com.nocknock.global.exception.GlobalErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.regex.Pattern;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;

@Service
@RequiredArgsConstructor
public class AuthTokenService {

    private static final Duration TOKEN_VALIDITY = Duration.ofDays(30);
    private static final String TOKEN_TYPE = "Bearer";
    private static final Pattern TOKEN_PATTERN = Pattern.compile("[A-Za-z0-9_-]{43}");
    private final AuthTokenRepository authTokenRepository;
    private final TokenProvider tokenProvider;
    private final Clock clock;

    @Transactional
    public AuthTokenResponse createAuthToken(User user) {
        String accessToken = tokenProvider.createToken();
        String tokenHash = tokenProvider.createTokenHash(accessToken);

        Instant issuedAt = clock.instant().truncatedTo(ChronoUnit.MICROS);
        Instant expiresAt = issuedAt.plus(TOKEN_VALIDITY);

        AuthToken authToken = AuthToken.createAuthToken(
                user,
                tokenHash,
                LocalDateTime.ofInstant(expiresAt, ZoneOffset.UTC)
        );

        authTokenRepository.save(authToken);

        return new AuthTokenResponse(
                accessToken,
                TOKEN_TYPE,
                TOKEN_VALIDITY.toSeconds(),
                expiresAt
        );
    }

    @Transactional(readOnly = true)
    public Long getUserIdByToken(String accessToken) {
        return getValidAuthToken(accessToken).getUser().getId();
    }

    @Transactional
    public void updateAuthTokenRevocation(String accessToken) {
        AuthToken authToken = getValidAuthToken(accessToken);

        LocalDateTime now = LocalDateTime.ofInstant(
                clock.instant().truncatedTo(ChronoUnit.MICROS),
                ZoneOffset.UTC
        );

        authToken.revoke(now);
    }

    private AuthToken getValidAuthToken(String accessToken) {
        if (accessToken == null
                || !TOKEN_PATTERN.matcher(accessToken).matches()) {
            throw new CustomException(GlobalErrorCode.UNAUTHORIZED);
        }

        String tokenHash = tokenProvider.createTokenHash(accessToken);

        AuthToken authToken = authTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() ->
                        new CustomException(GlobalErrorCode.UNAUTHORIZED)
                );

        LocalDateTime now = LocalDateTime.ofInstant(
                clock.instant(),
                ZoneOffset.UTC
        );

        if (authToken.isRevoked() || authToken.isExpired(now)) {
            throw new CustomException(GlobalErrorCode.UNAUTHORIZED);
        }

        return authToken;
    }
}