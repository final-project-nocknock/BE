package com.nocknock.domain.auth.controller;

import com.nocknock.domain.auth.dto.request.CreateUserRequest;
import com.nocknock.domain.auth.dto.response.AuthResponse;
import com.nocknock.domain.auth.exception.AuthErrorCode;
import com.nocknock.domain.auth.service.AuthService;
import com.nocknock.domain.auth.service.AuthTokenService;
import com.nocknock.domain.user.dto.response.UserResponse;
import com.nocknock.global.config.CorsConfig;
import com.nocknock.global.config.SecurityConfig;
import com.nocknock.global.exception.CustomException;
import com.nocknock.global.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AuthController.class)
@ContextConfiguration(classes = {
        AuthController.class, SecurityConfig.class,
        GlobalExceptionHandler.class, CorsConfig.class
})
class AuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private AuthTokenService authTokenService;

    @Test
    void allowsSignupWithoutAuthentication() throws Exception {
        var user = new UserResponse(1L, "user@example.com", false, null,
                Instant.parse("2026-12-19T09:00:00Z"));
        when(authService.createUser(any(CreateUserRequest.class)))
                .thenReturn(new AuthResponse("test-token", "Bearer", 2_592_000L,
                        Instant.parse("2027-01-18T09:00:00Z"), user));

        mockMvc.perform(post("/api/v1/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"user@example.com","password":"Example123!"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.code").value("COMMON200"))
                .andExpect(jsonPath("$.data.expiresIn").value(2_592_000))
                .andExpect(jsonPath("$.data.user.passwordHash").doesNotExist());
    }

    @Test
    void rejectsInvalidEmailBeforeCallingService() throws Exception {
        mockMvc.perform(post("/api/v1/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"invalid","password":"Example123!"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON400"))
                .andExpect(jsonPath("$.data").value(nullValue()));
        verifyNoInteractions(authService);
    }

    @Test
    void returnsConflictForDuplicateEmail() throws Exception {
        when(authService.createUser(any(CreateUserRequest.class)))
                .thenThrow(new CustomException(AuthErrorCode.EMAIL_ALREADY_EXISTS));

        mockMvc.perform(post("/api/v1/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"user@example.com","password":"Example123!"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("AUTH409"));
    }

    @Test
    void requiresAuthenticationForOtherApi() throws Exception {
        mockMvc.perform(get("/api/v1/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COMMON401"));
    }
}