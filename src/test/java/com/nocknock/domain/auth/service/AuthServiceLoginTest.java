package com.nocknock.domain.auth.service;

import com.nocknock.domain.auth.dto.request.LoginUserRequest;
import com.nocknock.domain.auth.dto.response.AuthTokenResponse;
import com.nocknock.domain.auth.exception.AuthErrorCode;
import com.nocknock.domain.user.entity.User;
import com.nocknock.domain.user.entity.UserType;
import com.nocknock.domain.user.repository.UserRepository;
import com.nocknock.global.exception.CustomException;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.junit.jupiter.api.BeforeEach;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuthServiceLoginTest {

    private final UserRepository userRepository = mock(UserRepository.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
    private final AuthTokenService authTokenService = mock(AuthTokenService.class);
    private static final String DUMMY_PASSWORD_HASH =
            "test-dummy-password-hash";

    private AuthService service;

    @BeforeEach
    void setUp() {
        when(passwordEncoder.encode(anyString()))
                .thenReturn(DUMMY_PASSWORD_HASH);

        service = new AuthService(
                userRepository,
                passwordEncoder,
                authTokenService
        );

        clearInvocations(passwordEncoder);
    }

    @Test
    void returnsTokenAndExistingUserAfterPasswordVerification() {
        var request = new LoginUserRequest("  USER@Example.COM  ", " Example123! ");
        User user = createUser();
        when(userRepository.findByEmail("user@example.com"))
                .thenReturn(Optional.of(user));
        when(passwordEncoder.matches(request.getPassword(), user.getPasswordHash()))
                .thenReturn(true);
        when(authTokenService.createAuthToken(user))
                .thenReturn(new AuthTokenResponse(
                        "test-token", "Bearer", 2_592_000L,
                        Instant.parse("2027-01-18T09:00:00Z")
                ));

        var response = service.createLogin(request);

        assertEquals("test-token", response.getAccessToken());
        assertEquals("Bearer", response.getTokenType());
        assertEquals(2_592_000L, response.getExpiresIn());
        assertEquals(Instant.parse("2027-01-18T09:00:00Z"), response.getExpiresAt());
        assertEquals(1L, response.getUser().getUserId());
        assertEquals("user@example.com", response.getUser().getEmail());
        assertEquals(Instant.parse("2026-12-19T09:00:00Z"),
                response.getUser().getCreatedAt());
        assertFalse(response.getUser().isOnboardingCompleted());
        verify(passwordEncoder).matches(" Example123! ", "stored-password-hash");
        verify(authTokenService).createAuthToken(user);
        verify(userRepository).findByEmail("user@example.com");
        verifyNoMoreInteractions(userRepository);
    }



    @Test
    void rejectsWrongPasswordWithoutIssuingToken() {
        User user = createUser();
        when(userRepository.findByEmail("user@example.com"))
                .thenReturn(Optional.of(user));
        when(passwordEncoder.matches("Example123!", user.getPasswordHash()))
                .thenReturn(false);

        assertInvalidCredentials();

        verifyNoInteractions(authTokenService);
    }

    @Test
    void rejectsUnknownEmailWithoutIssuingToken() {
        when(userRepository.findByEmail("user@example.com"))
                .thenReturn(Optional.empty());
        when(passwordEncoder.matches("Example123!", DUMMY_PASSWORD_HASH))
                .thenReturn(false);

        assertInvalidCredentials();

        verify(passwordEncoder).matches("Example123!", DUMMY_PASSWORD_HASH);
        verifyNoMoreInteractions(passwordEncoder);
        verifyNoInteractions(authTokenService);
    }

    @Test
    void rejectsUserWithoutPasswordWithoutIssuingToken() {
        User user = User.createMember("user@example.com", null);
        when(userRepository.findByEmail("user@example.com"))
                .thenReturn(Optional.of(user));
        when(passwordEncoder.matches("Example123!", DUMMY_PASSWORD_HASH))
                .thenReturn(false);

        assertInvalidCredentials();

        verify(passwordEncoder).matches("Example123!", DUMMY_PASSWORD_HASH);
        verifyNoMoreInteractions(passwordEncoder);
        verifyNoInteractions(authTokenService);
    }

    @Test
    void rejectsGuestWithoutIssuingToken() {
        User user = createUser();
        ReflectionTestUtils.setField(user, "userType", UserType.GUEST);

        when(userRepository.findByEmail("user@example.com"))
                .thenReturn(Optional.of(user));
        when(passwordEncoder.matches("Example123!", DUMMY_PASSWORD_HASH))
                .thenReturn(false);

        assertInvalidCredentials();

        verify(passwordEncoder).matches("Example123!", DUMMY_PASSWORD_HASH);
        verifyNoMoreInteractions(passwordEncoder);
        verifyNoInteractions(authTokenService);
    }

    @Test
    void preservesTokenStorageFailure() {
        User user = createUser();
        var failure = new IllegalStateException("simulated storage failure");
        when(userRepository.findByEmail("user@example.com"))
                .thenReturn(Optional.of(user));
        when(passwordEncoder.matches("Example123!", user.getPasswordHash()))
                .thenReturn(true);
        when(authTokenService.createAuthToken(user)).thenThrow(failure);

        var exception = assertThrows(IllegalStateException.class,
                () -> service.createLogin(
                        new LoginUserRequest("user@example.com", "Example123!")
                ));

        assertSame(failure, exception);
    }

    private void assertInvalidCredentials() {
        var exception = assertThrows(CustomException.class,
                () -> service.createLogin(
                        new LoginUserRequest("user@example.com", "Example123!")
                ));

        assertSame(AuthErrorCode.INVALID_CREDENTIALS, exception.getErrorCode());
    }

    private User createUser() {
        User user = User.createMember("user@example.com", "stored-password-hash");
        ReflectionTestUtils.setField(user, "id", 1L);
        ReflectionTestUtils.setField(user, "createdAt",
                LocalDateTime.of(2026, 12, 19, 9, 0));
        return user;
    }
}