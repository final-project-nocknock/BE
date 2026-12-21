package com.nocknock.domain.auth.controller;

import com.nocknock.domain.auth.dto.request.LoginUserRequest;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(AuthController.class)
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ContextConfiguration(classes = {
        AuthController.class, SecurityConfig.class,
        GlobalExceptionHandler.class, CorsConfig.class
})
class AuthLoginControllerTest {

    private static final String VALID_REQUEST = """
            {"email":"  USER@Example.COM  ","password":"Example123!"}
            """;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private AuthTokenService authTokenService;

    @Test
    void allowsLoginWithoutBearerTokenOrCsrfToken() throws Exception {
        stubSuccessfulLogin();

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_REQUEST))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.code").value("COMMON200"))
                .andExpect(jsonPath("$.data.accessToken").value("test-token"))
                .andExpect(jsonPath("$.data.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.data.expiresIn").value(2_592_000))
                .andExpect(jsonPath("$.data.user.userId").value(1))
                .andExpect(jsonPath("$.data.user.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.data.user.password").doesNotExist())
                .andExpect(jsonPath("$.data.tokenHash").doesNotExist());

        verify(authService).createLogin(argThat(request ->
                request.getEmail().equals("user@example.com")
                        && request.getPassword().equals("Example123!")
        ));
        verifyNoInteractions(authTokenService);
    }

    @Test
    void ignoresOldBearerTokenOnPublicLoginEndpoint() throws Exception {
        stubSuccessfulLogin();

        mockMvc.perform(post("/api/v1/auth/login")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + "a".repeat(43))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_REQUEST))
                .andExpect(status().isOk());

        verifyNoInteractions(authTokenService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Basic invalid", "Bearer invalid"})
    void ignoresMalformedAuthorizationOnPublicLoginEndpoint(String header) throws Exception {
        stubSuccessfulLogin();

        mockMvc.perform(post("/api/v1/auth/login")
                        .header(HttpHeaders.AUTHORIZATION, header)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_REQUEST))
                .andExpect(status().isOk());

        verifyNoInteractions(authTokenService);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"email\":\"invalid\",\"password\":\"Example123!\"}",
            "{\"email\":\"user@example.com\",\"password\":\"short\"}",
            "{\"email\":\"user@example.com\"}",
            "{\"password\":\"Example123!\"}",
            "{"
    })
    void rejectsInvalidRequestBeforeCallingService(String body) throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("COMMON400"))
                .andExpect(jsonPath("$.data").value(nullValue()));

        verifyNoInteractions(authService, authTokenService);
    }

    @Test
    void returnsAuth401ForInvalidCredentials() throws Exception {
        when(authService.createLogin(any(LoginUserRequest.class)))
                .thenThrow(new CustomException(AuthErrorCode.INVALID_CREDENTIALS));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_REQUEST))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("AUTH401"))
                .andExpect(jsonPath("$.message")
                        .value("이메일이나 비밀번호가 맞지 않습니다."))
                .andExpect(jsonPath("$.data").value(nullValue()));
    }

    @Test
    void stillRequiresAuthenticationForUserInfo() throws Exception {
        mockMvc.perform(get("/api/v1/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COMMON401"));
    }

    @Test
    void doesNotPermitGetLoginAsPublicEndpoint() throws Exception {
        mockMvc.perform(get("/api/v1/auth/login"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COMMON401"));
    }

    private void stubSuccessfulLogin() {
        var user = new UserResponse(
                1L, "user@example.com", false, null,
                Instant.parse("2026-12-19T09:00:00Z")
        );
        when(authService.createLogin(any(LoginUserRequest.class)))
                .thenReturn(new AuthResponse(
                        "test-token", "Bearer", 2_592_000L,
                        Instant.parse("2027-01-18T09:00:00Z"), user
                ));
    }
}