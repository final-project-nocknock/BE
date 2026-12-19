package com.nocknock.domain.auth.service;

import com.nocknock.domain.auth.entity.AuthToken;
import com.nocknock.domain.auth.repository.AuthTokenRepository;
import com.nocknock.domain.user.entity.User;
import com.nocknock.security.token.TokenProvider;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuthTokenServiceTest {

    @Test
    void storesTokenHashAndReturnsTokenWithThirtyDayExpiration() {
        AuthTokenRepository repository = mock(AuthTokenRepository.class);
        TokenProvider tokenProvider = mock(TokenProvider.class);

        Instant issuedAt = Instant.parse("2026-12-19T09:00:00.123456Z");
        Clock clock = Clock.fixed(issuedAt, ZoneOffset.UTC);

        AuthTokenService service = new AuthTokenService(
                repository,
                tokenProvider,
                clock
        );

        User user = User.createMember(
                "user@example.com",
                "test-password-hash"
        );

        String rawToken = "test-token";
        String tokenHash = "a".repeat(64);

        when(tokenProvider.createToken()).thenReturn(rawToken);
        when(tokenProvider.createTokenHash(rawToken)).thenReturn(tokenHash);

        var response = service.createAuthToken(user);

        ArgumentCaptor<AuthToken> captor =
                ArgumentCaptor.forClass(AuthToken.class);
        verify(repository).save(captor.capture());

        AuthToken savedToken = captor.getValue();
        Instant expectedExpiresAt = issuedAt.plus(Duration.ofDays(30));

        assertSame(user, savedToken.getUser());
        assertEquals(tokenHash, savedToken.getTokenHash());
        assertNull(savedToken.getRevokedAt());
        assertEquals(
                LocalDateTime.ofInstant(expectedExpiresAt, ZoneOffset.UTC),
                savedToken.getExpiresAt()
        );

        assertEquals(rawToken, response.getAccessToken());
        assertEquals("Bearer", response.getTokenType());
        assertEquals(2_592_000L, response.getExpiresIn());
        assertEquals(expectedExpiresAt, response.getExpiresAt());
    }
}