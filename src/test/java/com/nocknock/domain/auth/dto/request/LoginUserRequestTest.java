package com.nocknock.domain.auth.dto.request;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class LoginUserRequestTest {

    private static ValidatorFactory validatorFactory;
    private static Validator validator;

    @BeforeAll
    static void setUpValidator() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        validatorFactory.close();
    }

    @Test
    void normalizesEmailAndPreservesPassword() {
        var request = new LoginUserRequest(
                "  USER@Example.COM  ", " Example123! "
        );

        assertThat(request.getEmail()).isEqualTo("user@example.com");
        assertThat(request.getPassword()).isEqualTo(" Example123! ");
        assertThat(validator.validate(request)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(ints = {8, 64})
    void acceptsPasswordLengthBoundaries(int length) {
        var request = new LoginUserRequest(
                "user@example.com", "a".repeat(length)
        );

        assertThat(validator.validate(request)).isEmpty();
    }

    @ParameterizedTest(name = "invalid request case {index}")
    @MethodSource("invalidRequests")
    void rejectsInvalidInput(String email, String password, String field) {
        var request = new LoginUserRequest(email, password);

        assertThat(validator.validate(request))
                .anySatisfy(violation ->
                        assertThat(violation.getPropertyPath().toString())
                                .isEqualTo(field)
                );
    }

    private static Stream<Arguments> invalidRequests() {
        return Stream.of(
                Arguments.of(null, "Example123!", "email"),
                Arguments.of("", "Example123!", "email"),
                Arguments.of("   ", "Example123!", "email"),
                Arguments.of("invalid", "Example123!", "email"),
                Arguments.of("a".repeat(256) + "@example.com", "Example123!", "email"),
                Arguments.of("user@example.com", null, "password"),
                Arguments.of("user@example.com", "", "password"),
                Arguments.of("user@example.com", "        ", "password"),
                Arguments.of("user@example.com", "short", "password"),
                Arguments.of("user@example.com", "a".repeat(65), "password")
        );
    }
}