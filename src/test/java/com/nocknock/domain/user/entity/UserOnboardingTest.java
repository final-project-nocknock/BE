package com.nocknock.domain.user.entity;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class UserOnboardingTest {

    private static final LocalDateTime COMPLETED_AT =
            LocalDateTime.of(2026, 12, 21, 3, 0, 0, 123_456_000);

    @Test
    void startsWithoutOnboardingCompletion() {
        User user = createUser();

        assertNull(user.getOnboardingCompletedAt());
    }

    @Test
    void recordsFirstOnboardingCompletion() {
        User user = createUser();

        user.updateOnboardingCompletion(COMPLETED_AT);

        assertEquals(COMPLETED_AT, user.getOnboardingCompletedAt());
    }

    @ParameterizedTest
    @ValueSource(ints = {-60, 0, 60})
    void preservesFirstCompletionTimeOnRepeatedCalls(int minutes) {
        User user = createUser();
        user.updateOnboardingCompletion(COMPLETED_AT);

        user.updateOnboardingCompletion(COMPLETED_AT.plusMinutes(minutes));

        assertEquals(COMPLETED_AT, user.getOnboardingCompletedAt());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void rejectsNullWithoutChangingCompletionState(boolean alreadyCompleted) {
        User user = createUser();

        if (alreadyCompleted) {
            user.updateOnboardingCompletion(COMPLETED_AT);
        }

        LocalDateTime previous = user.getOnboardingCompletedAt();

        assertThrows(
                NullPointerException.class,
                () -> user.updateOnboardingCompletion(null)
        );

        assertEquals(previous, user.getOnboardingCompletedAt());
    }

    private User createUser() {
        return User.createMember(
                "user@example.com",
                "test-password-hash"
        );
    }
}