package com.nocknock.global.config;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SecurityConfigTest {

    private final PasswordEncoder passwordEncoder =
            new SecurityConfig().passwordEncoder();

    @Test
    void encodesPasswordAndVerifiesMatches() {
        String password = "테스트Password123!";
        String passwordHash = passwordEncoder.encode(password);

        assertNotEquals(password, passwordHash);
        assertTrue(passwordEncoder.matches(password, passwordHash));
        assertFalse(passwordEncoder.matches("WrongPassword123!", passwordHash));
    }
}