package com.nocknock.domain.auth.service;

import com.nocknock.domain.auth.dto.request.CreateUserRequest;
import com.nocknock.domain.auth.dto.response.AuthTokenResponse;
import com.nocknock.domain.auth.exception.AuthErrorCode;
import com.nocknock.domain.user.entity.User;
import com.nocknock.domain.user.entity.UserType;
import com.nocknock.domain.user.repository.UserRepository;
import com.nocknock.global.exception.CustomException;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AuthServiceTest {

    private final UserRepository userRepository = mock(UserRepository.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
    private final AuthTokenService authTokenService = mock(AuthTokenService.class);

    private final AuthService service = new AuthService(
            userRepository,
            passwordEncoder,
            authTokenService
    );

    @Test
    void createsMemberAndReturnsTokenAndUser() {
        var request = new CreateUserRequest(
                "  USER@example.com  ",
                "Example123!"
        );

        when(passwordEncoder.encode(request.getPassword()))
                .thenReturn("test-password-hash");

        when(userRepository.saveAndFlush(any(User.class)))
                .thenAnswer(invocation -> {
                    User user = invocation.getArgument(0);
                    ReflectionTestUtils.setField(user, "id", 1L);
                    ReflectionTestUtils.setField(
                            user,
                            "createdAt",
                            LocalDateTime.of(2026, 12, 19, 9, 0)
                    );
                    return user;
                });

        when(authTokenService.createAuthToken(any(User.class)))
                .thenReturn(new AuthTokenResponse(
                        "test-token",
                        "Bearer",
                        2_592_000L,
                        Instant.parse("2027-01-18T09:00:00Z")
                ));

        var response = service.createUser(request);

        var captor = org.mockito.ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(captor.capture());

        User savedUser = captor.getValue();
        assertEquals("user@example.com", savedUser.getEmail());
        assertEquals("test-password-hash", savedUser.getPasswordHash());
        assertEquals(UserType.MEMBER, savedUser.getUserType());
        verify(authTokenService).createAuthToken(savedUser);

        assertEquals("test-token", response.getAccessToken());
        assertEquals(1L, response.getUser().getUserId());
        assertFalse(response.getUser().isOnboardingCompleted());
        assertNull(response.getUser().getOnboardingCompletedAt());
        assertEquals(
                Instant.parse("2026-12-19T09:00:00Z"),
                response.getUser().getCreatedAt()
        );
    }

    @Test
    void rejectsEmailThatAlreadyExists() {
        var request = new CreateUserRequest(
                "user@example.com",
                "Example123!"
        );
        when(userRepository.existsByEmail(request.getEmail())).thenReturn(true);

        CustomException exception = assertThrows(
                CustomException.class,
                () -> service.createUser(request)
        );

        assertSame(AuthErrorCode.EMAIL_ALREADY_EXISTS, exception.getErrorCode());
        verify(userRepository, never()).saveAndFlush(any(User.class));
        verifyNoInteractions(passwordEncoder, authTokenService);
    }

    @Test
    void translatesDatabaseEmailDuplicateToAuthError() {
        var request = new CreateUserRequest(
                "user@example.com",
                "Example123!"
        );
        when(passwordEncoder.encode(any())).thenReturn("test-password-hash");

        ConstraintViolationException cause =
                mock(ConstraintViolationException.class);
        when(cause.getConstraintName()).thenReturn("users.uq_users_email");
        when(userRepository.saveAndFlush(any(User.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate", cause));

        CustomException exception = assertThrows(
                CustomException.class,
                () -> service.createUser(request)
        );

        assertSame(AuthErrorCode.EMAIL_ALREADY_EXISTS, exception.getErrorCode());
        verifyNoInteractions(authTokenService);
    }

    @Test
    void preservesOtherDatabaseErrors() {
        var request = new CreateUserRequest(
                "user@example.com",
                "Example123!"
        );
        when(passwordEncoder.encode(any())).thenReturn("test-password-hash");

        var failure = new DataIntegrityViolationException("other failure");
        when(userRepository.saveAndFlush(any(User.class))).thenThrow(failure);

        var exception = assertThrows(
                DataIntegrityViolationException.class,
                () -> service.createUser(request)
        );

        assertSame(failure, exception);
        verifyNoInteractions(authTokenService);
    }
}