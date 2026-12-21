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
import org.springframework.dao.DataAccessResourceFailureException;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuthTokenRevocationTest {

    private static final String RAW_TOKEN = "A".repeat(43);
    private static final String TOKEN_HASH = "b".repeat(64);
    private static final Instant NOW = Instant.parse("2026-12-20T09:00:00.123456Z");
    private static final LocalDateTime NOW_UTC = LocalDateTime.ofInstant(NOW, ZoneOffset.UTC);

    private final AuthTokenRepository repository = mock(AuthTokenRepository.class);
    private final TokenProvider tokenProvider = mock(TokenProvider.class);
    private final AuthTokenService service = new AuthTokenService(
            repository, tokenProvider, Clock.fixed(NOW, ZoneOffset.UTC)
    );

    @Test
    void revokesRequestedTokenAndLeavesAnotherTokenUsable() {
        User user = mock(User.class);
        when(user.getId()).thenReturn(42L);
        AuthToken current = AuthToken.createAuthToken(user, TOKEN_HASH, NOW_UTC.plusDays(1));
        AuthToken other = AuthToken.createAuthToken(user, "c".repeat(64), NOW_UTC.plusDays(1));
        stubCurrent(current);
        when(tokenProvider.createTokenHash("B".repeat(43))).thenReturn("c".repeat(64));
        when(repository.findByTokenHash("c".repeat(64))).thenReturn(Optional.of(other));

        service.updateAuthTokenRevocation(RAW_TOKEN);

        assertEquals(NOW_UTC, current.getRevokedAt());
        assertNull(other.getRevokedAt());
        assertUnauthorized(() -> service.getUserIdByToken(RAW_TOKEN));
        assertEquals(42L, service.getUserIdByToken("B".repeat(43)));
    }

    @ParameterizedTest(name = "invalid token case {index}")
    @MethodSource("invalidTokens")
    void rejectsMalformedTokenBeforeHashingOrQuerying(String token) {
        assertUnauthorized(() -> service.updateAuthTokenRevocation(token));
        verifyNoInteractions(repository, tokenProvider);
    }

    private static Stream<String> invalidTokens() {
        return Stream.of(null, "", "invalid", "A".repeat(44), "+".repeat(43));
    }

    @Test
    void rejectsUnknownToken() {
        when(tokenProvider.createTokenHash(RAW_TOKEN)).thenReturn(TOKEN_HASH);
        when(repository.findByTokenHash(TOKEN_HASH)).thenReturn(Optional.empty());

        assertUnauthorized(() -> service.updateAuthTokenRevocation(RAW_TOKEN));
    }

    @Test
    void rejectsExpiredTokenWithoutChangingRevocationTime() {
        AuthToken token = token(NOW_UTC);
        stubCurrent(token);

        assertUnauthorized(() -> service.updateAuthTokenRevocation(RAW_TOKEN));

        assertNull(token.getRevokedAt());
    }

    @Test
    void rejectsRevokedTokenAndPreservesFirstRevocationTime() {
        AuthToken token = token(NOW_UTC.plusDays(1));
        LocalDateTime firstRevocation = NOW_UTC.minusSeconds(1);
        token.revoke(firstRevocation);
        stubCurrent(token);

        assertUnauthorized(() -> service.updateAuthTokenRevocation(RAW_TOKEN));

        assertEquals(firstRevocation, token.getRevokedAt());
    }

    @Test
    void preservesDatabaseFailureInsteadOfReturningUnauthorized() {
        var failure = new DataAccessResourceFailureException("simulated database failure");
        when(tokenProvider.createTokenHash(RAW_TOKEN)).thenReturn(TOKEN_HASH);
        when(repository.findByTokenHash(TOKEN_HASH)).thenThrow(failure);

        var exception = assertThrows(DataAccessResourceFailureException.class,
                () -> service.updateAuthTokenRevocation(RAW_TOKEN));

        assertSame(failure, exception);
    }

    private AuthToken token(LocalDateTime expiresAt) {
        return AuthToken.createAuthToken(mock(User.class), TOKEN_HASH, expiresAt);
    }

    private void stubCurrent(AuthToken token) {
        when(tokenProvider.createTokenHash(RAW_TOKEN)).thenReturn(TOKEN_HASH);
        when(repository.findByTokenHash(TOKEN_HASH)).thenReturn(Optional.of(token));
    }

    private void assertUnauthorized(Runnable action) {
        var exception = assertThrows(CustomException.class, action::run);
        assertSame(GlobalErrorCode.UNAUTHORIZED, exception.getErrorCode());
    }
}