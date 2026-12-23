package com.nocknock.domain.auth.service;

import com.nocknock.domain.auth.dto.request.CreateUserRequest;
import com.nocknock.domain.auth.dto.request.LoginUserRequest;
import com.nocknock.domain.auth.dto.response.AuthTokenResponse;
import com.nocknock.domain.auth.exception.AuthErrorCode;
import com.nocknock.domain.user.entity.User;
import com.nocknock.domain.user.entity.UserType;
import com.nocknock.domain.user.repository.UserRepository;
import com.nocknock.global.exception.CustomException;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class AuthServiceTest {

    private static final String EMAIL = "user@example.com";
    private static final String PASSWORD = "Example123!";
    private static final String MEMBER_PASSWORD_HASH =
            "test-member-password-hash";
    private static final String DUMMY_PASSWORD_HASH =
            "test-dummy-password-hash";

    private final UserRepository userRepository = mock(UserRepository.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
    private final AuthTokenService authTokenService = mock(AuthTokenService.class);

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

        // 각 테스트에서는 생성자 초기화 이후의 호출만 검증한다.
        clearInvocations(passwordEncoder);
    }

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

        var captor = ArgumentCaptor.forClass(User.class);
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
        when(userRepository.existsByEmail(request.getEmail()))
                .thenReturn(true);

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
        when(passwordEncoder.encode(any()))
                .thenReturn("test-password-hash");

        ConstraintViolationException cause =
                mock(ConstraintViolationException.class);
        when(cause.getConstraintName())
                .thenReturn("users.uq_users_email");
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
        when(passwordEncoder.encode(any()))
                .thenReturn("test-password-hash");

        var failure = new DataIntegrityViolationException("other failure");
        when(userRepository.saveAndFlush(any(User.class)))
                .thenThrow(failure);

        var exception = assertThrows(
                DataIntegrityViolationException.class,
                () -> service.createUser(request)
        );

        assertSame(failure, exception);
        verifyNoInteractions(authTokenService);
    }

    @Test
    void rejectsUnknownEmailAfterCheckingDummyPasswordHash() {
        when(userRepository.findByEmail(EMAIL))
                .thenReturn(Optional.empty());
        when(passwordEncoder.matches(PASSWORD, DUMMY_PASSWORD_HASH))
                .thenReturn(false);

        assertLoginRejected(DUMMY_PASSWORD_HASH);
    }

    @Test
    void rejectsGuestAfterCheckingDummyPasswordHash() {
        User user = mock(User.class);
        when(user.getUserType()).thenReturn(UserType.GUEST);
        when(userRepository.findByEmail(EMAIL))
                .thenReturn(Optional.of(user));
        when(passwordEncoder.matches(PASSWORD, DUMMY_PASSWORD_HASH))
                .thenReturn(false);

        assertLoginRejected(DUMMY_PASSWORD_HASH);
    }

    @Test
    void rejectsMemberWithoutPasswordHashAfterCheckingDummyPasswordHash() {
        User user = User.createMember(EMAIL, MEMBER_PASSWORD_HASH);
        ReflectionTestUtils.setField(user, "passwordHash", null);

        when(userRepository.findByEmail(EMAIL))
                .thenReturn(Optional.of(user));
        when(passwordEncoder.matches(PASSWORD, DUMMY_PASSWORD_HASH))
                .thenReturn(false);

        assertLoginRejected(DUMMY_PASSWORD_HASH);
    }

    @Test
    void rejectsIncorrectPasswordAfterCheckingMemberPasswordHash() {
        User user = User.createMember(EMAIL, MEMBER_PASSWORD_HASH);

        when(userRepository.findByEmail(EMAIL))
                .thenReturn(Optional.of(user));
        when(passwordEncoder.matches(PASSWORD, MEMBER_PASSWORD_HASH))
                .thenReturn(false);

        assertLoginRejected(MEMBER_PASSWORD_HASH);
    }

    @Test
    void rejectsUnknownEmailEvenWhenDummyPasswordMatches() {
        when(userRepository.findByEmail(EMAIL))
                .thenReturn(Optional.empty());
        when(passwordEncoder.matches(PASSWORD, DUMMY_PASSWORD_HASH))
                .thenReturn(true);

        assertLoginRejected(DUMMY_PASSWORD_HASH);
    }

    @Test
    void createsLoginAndReturnsTokenAndUser() {
        var request = new LoginUserRequest(EMAIL, PASSWORD);
        User user = User.createMember(EMAIL, MEMBER_PASSWORD_HASH);

        ReflectionTestUtils.setField(user, "id", 1L);
        ReflectionTestUtils.setField(
                user,
                "createdAt",
                LocalDateTime.of(2026, 12, 19, 9, 0)
        );

        when(userRepository.findByEmail(EMAIL))
                .thenReturn(Optional.of(user));
        when(passwordEncoder.matches(PASSWORD, MEMBER_PASSWORD_HASH))
                .thenReturn(true);
        when(authTokenService.createAuthToken(user))
                .thenReturn(new AuthTokenResponse(
                        "test-token",
                        "Bearer",
                        2_592_000L,
                        Instant.parse("2027-01-18T09:00:00Z")
                ));

        var response = service.createLogin(request);

        assertEquals("test-token", response.getAccessToken());
        assertEquals(1L, response.getUser().getUserId());
        assertFalse(response.getUser().isOnboardingCompleted());
        assertNull(response.getUser().getOnboardingCompletedAt());
        assertEquals(
                Instant.parse("2026-12-19T09:00:00Z"),
                response.getUser().getCreatedAt()
        );

        verify(passwordEncoder).matches(PASSWORD, MEMBER_PASSWORD_HASH);
        verifyNoMoreInteractions(passwordEncoder);
        verify(authTokenService).createAuthToken(user);
        verifyNoMoreInteractions(authTokenService);
    }

    private void assertLoginRejected(String expectedPasswordHash) {
        var request = new LoginUserRequest(EMAIL, PASSWORD);

        CustomException exception = assertThrows(
                CustomException.class,
                () -> service.createLogin(request)
        );

        assertSame(
                AuthErrorCode.INVALID_CREDENTIALS,
                exception.getErrorCode()
        );

        verify(passwordEncoder).matches(PASSWORD, expectedPasswordHash);
        verifyNoMoreInteractions(passwordEncoder);
        verifyNoInteractions(authTokenService);
    }
}