package com.nocknock.domain.auth.service;

import com.nocknock.domain.auth.dto.request.CreateUserRequest;
import com.nocknock.domain.auth.dto.request.LoginUserRequest;
import com.nocknock.domain.auth.dto.response.AuthResponse;
import com.nocknock.domain.auth.dto.response.AuthTokenResponse;
import com.nocknock.domain.auth.exception.AuthErrorCode;
import com.nocknock.domain.user.dto.response.UserResponse;
import com.nocknock.domain.user.entity.User;
import com.nocknock.domain.user.entity.UserType;
import com.nocknock.domain.user.repository.UserRepository;
import com.nocknock.global.exception.CustomException;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class AuthService {

    private static final String EMAIL_UNIQUE_CONSTRAINT = "uq_users_email";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthTokenService authTokenService;
    private final String dummyPasswordHash;

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            AuthTokenService authTokenService
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.authTokenService = authTokenService;
        this.dummyPasswordHash = passwordEncoder.encode(
                UUID.randomUUID().toString()
        );
    }

    @Transactional
    public AuthResponse createUser(CreateUserRequest request) {
        if (userRepository.existsByEmail(request.getEmail())) {
            throw new CustomException(AuthErrorCode.EMAIL_ALREADY_EXISTS);
        }

        String passwordHash = passwordEncoder.encode(request.getPassword());
        User user = User.createMember(request.getEmail(), passwordHash);

        User savedUser;
        try {
            savedUser = userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            if (isEmailDuplicate(e)) {
                throw new CustomException(AuthErrorCode.EMAIL_ALREADY_EXISTS);
            }
            throw e;
        }

        AuthTokenResponse token = authTokenService.createAuthToken(savedUser);

        return AuthResponse.from(token, UserResponse.from(savedUser));
    }

    @Transactional
    public AuthResponse createLogin(LoginUserRequest request) {
        User user = userRepository.findByEmail(request.getEmail())
                .orElse(null);

        boolean authenticatable = user != null
                && user.getUserType() == UserType.MEMBER
                && user.getPasswordHash() != null;

        String passwordHash = authenticatable
                ? user.getPasswordHash()
                : dummyPasswordHash;

        boolean passwordMatches = passwordEncoder.matches(
                request.getPassword(),
                passwordHash
        );

        if (!authenticatable || !passwordMatches) {
            throw new CustomException(AuthErrorCode.INVALID_CREDENTIALS);
        }

        AuthTokenResponse token = authTokenService.createAuthToken(user);

        return AuthResponse.from(token, UserResponse.from(user));
    }

    private boolean isEmailDuplicate(Throwable exception) {
        Throwable cause = exception;

        while (cause != null) {
            if (cause instanceof ConstraintViolationException violation) {
                String name = violation.getConstraintName();

                if (name != null
                        && (name.equals(EMAIL_UNIQUE_CONSTRAINT)
                        || name.endsWith("." + EMAIL_UNIQUE_CONSTRAINT))) {
                    return true;
                }
            }

            cause = cause.getCause();
        }

        return false;
    }
}