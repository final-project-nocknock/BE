package com.nocknock.domain.auth.controller;

import com.nocknock.domain.auth.service.AuthService;
import com.nocknock.domain.auth.service.AuthTokenService;
import com.nocknock.global.config.CorsConfig;
import com.nocknock.global.config.SecurityConfig;
import com.nocknock.global.exception.CustomException;
import com.nocknock.global.exception.GlobalErrorCode;
import com.nocknock.global.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(AuthController.class)
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ContextConfiguration(classes = {
        AuthController.class, SecurityConfig.class,
        GlobalExceptionHandler.class, CorsConfig.class
})
class AuthLogoutControllerTest {

    private static final String TOKEN = "A".repeat(43);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private AuthTokenService authTokenService;

    @ParameterizedTest
    @ValueSource(strings = {"Bearer ", "bearer ", "BEARER   "})
    void revokesHeaderTokenWithoutCsrfToken(String prefix) throws Exception {
        when(authTokenService.getUserIdByToken(TOKEN)).thenReturn(42L);

        mockMvc.perform(post("/api/v1/auth/logout")
                        .header(HttpHeaders.AUTHORIZATION, prefix + TOKEN)
                        .param("accessToken", "B".repeat(43)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.code").value("COMMON200"))
                .andExpect(jsonPath("$.data").value(nullValue()));

        verify(authTokenService).getUserIdByToken(TOKEN);
        verify(authTokenService).updateAuthTokenRevocation(TOKEN);
        verifyNoMoreInteractions(authTokenService);
    }

    @Test
    void rejectsMissingToken() throws Exception {
        mockMvc.perform(post("/api/v1/auth/logout"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(jsonPath("$.code").value("COMMON401"));

        verifyNoInteractions(authTokenService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Basic invalid", "Bearer invalid"})
    void rejectsMalformedAuthorization(String header) throws Exception {
        mockMvc.perform(post("/api/v1/auth/logout")
                        .header(HttpHeaders.AUTHORIZATION, header))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COMMON401"));

        verifyNoInteractions(authTokenService);
    }

    @Test
    void rejectsDuplicateAuthorizationHeaders() throws Exception {
        mockMvc.perform(post("/api/v1/auth/logout")
                        .header(HttpHeaders.AUTHORIZATION,
                                "Bearer " + TOKEN, "Bearer " + "B".repeat(43)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COMMON401"));

        verifyNoInteractions(authTokenService);
    }

    @Test
    void rejectsTokenThatFailsAuthentication() throws Exception {
        when(authTokenService.getUserIdByToken(TOKEN))
                .thenThrow(new CustomException(GlobalErrorCode.UNAUTHORIZED));

        mockMvc.perform(post("/api/v1/auth/logout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COMMON401"));

        verify(authTokenService, never()).updateAuthTokenRevocation(anyString());
    }

    @Test
    void rejectsTokenInvalidatedBetweenAuthenticationAndRevocation() throws Exception {
        when(authTokenService.getUserIdByToken(TOKEN)).thenReturn(42L);
        doThrow(new CustomException(GlobalErrorCode.UNAUTHORIZED))
                .when(authTokenService).updateAuthTokenRevocation(TOKEN);

        mockMvc.perform(post("/api/v1/auth/logout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(jsonPath("$.code").value("COMMON401"));
    }

    @Test
    void rejectsPreviouslyRevokedTokenOnFollowingRequest() throws Exception {
        when(authTokenService.getUserIdByToken(TOKEN))
                .thenReturn(42L)
                .thenThrow(new CustomException(GlobalErrorCode.UNAUTHORIZED));

        mockMvc.perform(post("/api/v1/auth/logout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/auth/logout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COMMON401"));

        verify(authTokenService, times(1)).updateAuthTokenRevocation(TOKEN);
    }
}