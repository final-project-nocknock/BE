package com.nocknock.domain.user.service;

import com.nocknock.domain.user.entity.User;
import com.nocknock.domain.user.repository.UserRepository;
import com.nocknock.global.exception.CustomException;
import com.nocknock.global.exception.GlobalErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import java.time.Clock;
import java.time.ZoneOffset;

class UserServiceTest {

    private final UserRepository repository = mock(UserRepository.class);
    private final UserService service = new UserService(
            repository,
            Clock.fixed(
                    Instant.parse("2026-12-21T03:00:00Z"),
                    ZoneOffset.UTC
            )
    );

    @Test
    void returnsCurrentUserWithIncompleteOnboarding() {
        User user = storedUser();
        when(repository.findById(42L)).thenReturn(Optional.of(user));

        var response = service.getUser(42L);

        assertEquals(42L, response.getUserId());
        assertEquals("user@example.com", response.getEmail());
        assertFalse(response.isOnboardingCompleted());
        assertNull(response.getOnboardingCompletedAt());
        assertEquals(Instant.parse("2026-12-19T09:00:00Z"), response.getCreatedAt());
    }

    @Test
    void derivesOnboardingCompletionFromCompletionTime() {
        User user = storedUser();
        ReflectionTestUtils.setField(user, "onboardingCompletedAt",
                LocalDateTime.of(2026, 12, 19, 9, 5));
        when(repository.findById(42L)).thenReturn(Optional.of(user));

        var response = service.getUser(42L);

        assertTrue(response.isOnboardingCompleted());
        assertEquals(Instant.parse("2026-12-19T09:05:00Z"), response.getOnboardingCompletedAt());
    }

    @Test
    void rejectsAuthenticationForMissingUser() {
        when(repository.findById(42L)).thenReturn(Optional.empty());

        var exception = assertThrows(CustomException.class, () -> service.getUser(42L));
        assertSame(GlobalErrorCode.UNAUTHORIZED, exception.getErrorCode());
    }

    @Test
    void preservesDatabaseFailure() {
        var failure = new DataAccessResourceFailureException("테스트용 DB 연결 실패");
        when(repository.findById(42L)).thenThrow(failure);

        var exception = assertThrows(DataAccessResourceFailureException.class,
                () -> service.getUser(42L));
        assertSame(failure, exception);
    }

    private User storedUser() {
        User user = User.createMember("user@example.com", "test-password-hash");
        ReflectionTestUtils.setField(user, "id", 42L);
        ReflectionTestUtils.setField(user, "createdAt", LocalDateTime.of(2026, 12, 19, 9, 0));
        return user;
    }
}