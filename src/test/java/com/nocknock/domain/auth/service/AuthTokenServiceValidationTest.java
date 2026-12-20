package com.nocknock.domain.auth.service;

import com.nocknock.domain.auth.entity.AuthToken;
import com.nocknock.domain.auth.repository.AuthTokenRepository;
import com.nocknock.domain.user.entity.User;
import com.nocknock.global.exception.CustomException;
import com.nocknock.global.exception.GlobalErrorCode;
import com.nocknock.security.token.TokenProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataAccessResourceFailureException;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AuthTokenServiceValidationTest {

    private static final String RAW_TOKEN = "A".repeat(43);
    private static final String TOKEN_HASH = "b".repeat(64);
    private static final Instant NOW = Instant.parse("2026-12-19T09:00:00.123456Z");
    private static final LocalDateTime NOW_UTC = LocalDateTime.ofInstant(NOW, ZoneOffset.UTC);

    private final AuthTokenRepository repository = mock(AuthTokenRepository.class);
    private final TokenProvider tokenProvider = mock(TokenProvider.class);
    private final AuthTokenService service = new AuthTokenService(
            repository, tokenProvider, Clock.fixed(NOW, ZoneOffset.UTC)
    );

    @Test
    void returnsUserIdJustBeforeExpiration() {
        AuthToken token = storedToken(NOW_UTC.plusNanos(1_000));
        stubStoredToken(token);

        assertEquals(42L, service.getUserIdByToken(RAW_TOKEN));
        verify(repository).findByTokenHash(TOKEN_HASH);
    }

    @ParameterizedTest(name = "잘못된 토큰 형식 {index}")
    @MethodSource("invalidTokens")
    void rejectsInvalidFormatBeforeHashingOrQuerying(String input) {
        assertUnauthorized(() -> service.getUserIdByToken(input));
        verifyNoInteractions(repository, tokenProvider);
    }

    static Stream<String> invalidTokens() {
        return Stream.of(null, "", " ", "invalid-token", "A".repeat(44), "+".repeat(43));
    }

    @Test
    void rejectsUnknownToken() {
        when(tokenProvider.createTokenHash(RAW_TOKEN)).thenReturn(TOKEN_HASH);
        when(repository.findByTokenHash(TOKEN_HASH)).thenReturn(Optional.empty());

        assertUnauthorized(() -> service.getUserIdByToken(RAW_TOKEN));
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1, -3600})
    void rejectsAtAndAfterExpiration(long secondsUntilExpiration) {
        stubStoredToken(storedToken(NOW_UTC.plusSeconds(secondsUntilExpiration)));

        assertUnauthorized(() -> service.getUserIdByToken(RAW_TOKEN));
    }

    @Test
    void rejectsRevokedTokenBeforeExpiration() {
        AuthToken token = storedToken(NOW_UTC.plusDays(1));
        token.revoke(NOW_UTC.minusSeconds(1));
        stubStoredToken(token);

        assertUnauthorized(() -> service.getUserIdByToken(RAW_TOKEN));
    }

    @Test
    void preservesDatabaseFailureInsteadOfTreatingItAsInvalidToken() {
        var failure = new DataAccessResourceFailureException("테스트용 DB 연결 실패");
        when(tokenProvider.createTokenHash(RAW_TOKEN)).thenReturn(TOKEN_HASH);
        when(repository.findByTokenHash(TOKEN_HASH)).thenThrow(failure);

        var exception = assertThrows(DataAccessResourceFailureException.class,
                () -> service.getUserIdByToken(RAW_TOKEN));
        assertSame(failure, exception);
    }

    private AuthToken storedToken(LocalDateTime expiresAt) {
        User user = mock(User.class);
        when(user.getId()).thenReturn(42L);
        return AuthToken.createAuthToken(user, TOKEN_HASH, expiresAt);
    }

    private void stubStoredToken(AuthToken token) {
        when(tokenProvider.createTokenHash(RAW_TOKEN)).thenReturn(TOKEN_HASH);
        when(repository.findByTokenHash(TOKEN_HASH)).thenReturn(Optional.of(token));
    }

    private void assertUnauthorized(Runnable action) {
        CustomException exception = assertThrows(CustomException.class, action::run);
        assertSame(GlobalErrorCode.UNAUTHORIZED, exception.getErrorCode());
    }
}