package com.nocknock.domain.user.controller;

import com.nocknock.domain.auth.service.AuthTokenService;
import com.nocknock.domain.user.dto.response.UserResponse;
import com.nocknock.domain.user.service.UserService;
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
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(UserController.class)
@ContextConfiguration(classes = {
        UserController.class, SecurityConfig.class,
        GlobalExceptionHandler.class, CorsConfig.class
})
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
class UserOnboardingControllerTest {

    private static final String PATH = "/api/v1/users/me/onboarding";
    private static final String TOKEN = "A".repeat(43);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthTokenService authTokenService;

    @MockitoBean
    private UserService userService;

    @Test
    void updatesAuthenticatedUserWithoutBodyOrCsrfToken() throws Exception {
        when(authTokenService.getUserIdByToken(TOKEN)).thenReturn(42L);
        when(userService.updateOnboardingCompletion(42L)).thenReturn(new UserResponse(
                42L, "user@example.com", true,
                Instant.parse("2026-12-21T03:00:00.123456Z"),
                Instant.parse("2026-12-19T09:00:00Z")
        ));

        mockMvc.perform(patch(PATH)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN)
                        .param("userId", "999")
                        .param("onboardingCompletedAt", "2000-01-01T00:00:00Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.code").value("COMMON200"))
                .andExpect(jsonPath("$.data.userId").value(42))
                .andExpect(jsonPath("$.data.email").value("user@example.com"))
                .andExpect(jsonPath("$.data.onboardingCompleted").value(true))
                .andExpect(jsonPath("$.data.onboardingCompletedAt")
                        .value("2026-12-21T03:00:00.123456Z"))
                .andExpect(jsonPath("$.data.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.data.password").doesNotExist())
                .andExpect(jsonPath("$.data.tokenHash").doesNotExist())
                .andExpect(jsonPath("$.data.accessToken").doesNotExist());

        verify(userService).updateOnboardingCompletion(42L);
        verify(userService, never()).updateOnboardingCompletion(999L);
    }

    @Test
    void rejectsMissingToken() throws Exception {
        mockMvc.perform(patch(PATH))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(jsonPath("$.code").value("COMMON401"));

        verifyNoInteractions(authTokenService, userService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Bearer invalid", "Basic invalid"})
    void rejectsMalformedAuthorization(String header) throws Exception {
        mockMvc.perform(patch(PATH).header(HttpHeaders.AUTHORIZATION, header))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COMMON401"));

        verifyNoInteractions(authTokenService, userService);
    }

    @Test
    void rejectsDuplicateAuthorizationHeaders() throws Exception {
        mockMvc.perform(patch(PATH).header(HttpHeaders.AUTHORIZATION,
                        "Bearer " + TOKEN, "Bearer " + "B".repeat(43)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COMMON401"));

        verifyNoInteractions(authTokenService, userService);
    }

    @Test
    void rejectsTokenThatFailsValidation() throws Exception {
        when(authTokenService.getUserIdByToken(TOKEN))
                .thenThrow(new CustomException(GlobalErrorCode.UNAUTHORIZED));

        mockMvc.perform(patch(PATH).header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COMMON401"));

        verifyNoInteractions(userService);
    }

    @Test
    void rejectsTokenOnlyPassedInQuery() throws Exception {
        mockMvc.perform(patch(PATH).param("accessToken", TOKEN))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COMMON401"));

        verifyNoInteractions(authTokenService, userService);
    }

    @Test
    void rejectsUnexpectedPrincipalType() throws Exception {
        mockMvc.perform(patch(PATH).with(user("unexpected")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COMMON401"));

        verifyNoInteractions(userService);
    }

    @Test
    void rejectsUserMissingAfterAuthentication() throws Exception {
        when(authTokenService.getUserIdByToken(TOKEN)).thenReturn(42L);
        when(userService.updateOnboardingCompletion(42L))
                .thenThrow(new CustomException(GlobalErrorCode.UNAUTHORIZED));

        mockMvc.perform(patch(PATH).header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COMMON401"));
    }

    @Test
    void returnsCommon500WithoutExposingDatabaseDetails() throws Exception {
        when(authTokenService.getUserIdByToken(TOKEN)).thenReturn(42L);
        when(userService.updateOnboardingCompletion(42L))
                .thenThrow(new DataAccessResourceFailureException("테스트용 내부 DB 오류"));

        mockMvc.perform(patch(PATH).header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("COMMON500"))
                .andExpect(jsonPath("$.message").value("서버 내부 오류가 발생했습니다."))
                .andExpect(jsonPath("$.data").value(nullValue()))
                .andExpect(jsonPath("$.stackTrace").doesNotExist());
    }

    @Test
    void doesNotMakeOnboardingPathPublic() throws Exception {
        mockMvc.perform(get(PATH))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COMMON401"));
    }
}