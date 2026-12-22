package com.nocknock.domain.user.service;

import com.nocknock.domain.user.entity.User;
import com.nocknock.domain.user.repository.UserRepository;
import com.nocknock.global.exception.CustomException;
import com.nocknock.global.exception.GlobalErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class UserOnboardingServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-21T03:00:00.123456789Z");
    private static final Instant EXPECTED = NOW.truncatedTo(ChronoUnit.MICROS);

    private final UserRepository repository = mock(UserRepository.class);
    private final Clock clock = mock(Clock.class);
    private final UserService service = new UserService(repository, clock);

    @Test
    void recordsServerTimeInUtcWithMicrosecondPrecisionAndReturnsUser() {
        User user = storedUser();
        when(repository.findByIdForUpdate(42L)).thenReturn(Optional.of(user));
        when(clock.instant()).thenReturn(NOW);

        var response = service.updateOnboardingCompletion(42L);

        assertEquals(LocalDateTime.ofInstant(EXPECTED, ZoneOffset.UTC),
                user.getOnboardingCompletedAt());
        assertEquals(42L, response.getUserId());
        assertEquals("user@example.com", response.getEmail());
        assertTrue(response.isOnboardingCompleted());
        assertEquals(EXPECTED, response.getOnboardingCompletedAt());
        assertEquals(Instant.parse("2026-12-19T09:00:00Z"), response.getCreatedAt());
        verify(repository).findByIdForUpdate(42L);
        verifyNoMoreInteractions(repository);
    }

    @Test
    void preservesFirstCompletionTimeOnRepeatedRequests() {
        User user = storedUser();
        when(repository.findByIdForUpdate(42L)).thenReturn(Optional.of(user));
        when(clock.instant()).thenReturn(NOW, NOW.plusSeconds(60));

        var first = service.updateOnboardingCompletion(42L);
        var second = service.updateOnboardingCompletion(42L);

        assertEquals(EXPECTED, first.getOnboardingCompletedAt());
        assertEquals(first.getOnboardingCompletedAt(), second.getOnboardingCompletedAt());
        assertTrue(second.isOnboardingCompleted());
    }

    @Test
    void keepsExistingCompletionTimeWhenUserIsAlreadyOnboarded() {
        User user = storedUser();
        Instant previous = Instant.parse("2026-12-20T03:00:00Z");
        user.updateOnboardingCompletion(LocalDateTime.ofInstant(previous, ZoneOffset.UTC));
        when(repository.findByIdForUpdate(42L)).thenReturn(Optional.of(user));
        when(clock.instant()).thenReturn(NOW);

        var response = service.updateOnboardingCompletion(42L);

        assertEquals(previous, response.getOnboardingCompletedAt());
        assertTrue(response.isOnboardingCompleted());
    }

    @Test
    void rejectsMissingAuthenticatedUser() {
        when(repository.findByIdForUpdate(42L)).thenReturn(Optional.empty());

        var exception = assertThrows(CustomException.class,
                () -> service.updateOnboardingCompletion(42L));

        assertSame(GlobalErrorCode.UNAUTHORIZED, exception.getErrorCode());
        verifyNoInteractions(clock);
    }

    @Test
    void preservesDatabaseFailure() {
        var failure = new DataAccessResourceFailureException("테스트용 DB 연결 실패");
        when(repository.findByIdForUpdate(42L)).thenThrow(failure);

        var exception = assertThrows(DataAccessResourceFailureException.class,
                () -> service.updateOnboardingCompletion(42L));

        assertSame(failure, exception);
        verifyNoInteractions(clock);
    }

    private User storedUser() {
        User user = User.createMember("user@example.com", "test-password-hash");
        ReflectionTestUtils.setField(user, "id", 42L);
        ReflectionTestUtils.setField(user, "createdAt", LocalDateTime.of(2026, 12, 19, 9, 0));
        return user;
    }
}