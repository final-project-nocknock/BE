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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(UserController.class)
@ContextConfiguration(classes = {
        UserController.class, SecurityConfig.class,
        GlobalExceptionHandler.class, CorsConfig.class
})
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
class UserControllerTest {

    private static final String TOKEN = "A".repeat(43);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthTokenService authTokenService;

    @MockitoBean
    private UserService userService;

    @Test
    void returnsAuthenticatedUserAndIgnoresRequestedUserId() throws Exception {
        when(authTokenService.getUserIdByToken(TOKEN)).thenReturn(42L);
        when(userService.getUser(42L)).thenReturn(new UserResponse(
                42L, "user@example.com", false, null,
                Instant.parse("2026-12-19T09:00:00Z")
        ));

        mockMvc.perform(get("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN)
                        .param("userId", "999"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.code").value("COMMON200"))
                .andExpect(jsonPath("$.data.userId").value(42))
                .andExpect(jsonPath("$.data.email").value("user@example.com"))
                .andExpect(jsonPath("$.data.onboardingCompleted").value(false))
                .andExpect(jsonPath("$.data.onboardingCompletedAt").value(nullValue()))
                .andExpect(jsonPath("$.data.createdAt").value("2026-12-19T09:00:00Z"))
                .andExpect(jsonPath("$.data.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.data.tokenHash").doesNotExist())
                .andExpect(jsonPath("$.data.accessToken").doesNotExist());

        verify(userService).getUser(42L);
        verify(userService, never()).getUser(999L);
    }

    @Test
    void rejectsMissingToken() throws Exception {
        mockMvc.perform(get("/api/v1/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COMMON401"));
        verifyNoInteractions(authTokenService, userService);
    }

    @Test
    void rejectsMalformedToken() throws Exception {
        mockMvc.perform(get("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer invalid"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COMMON401"));
        verifyNoInteractions(authTokenService, userService);
    }

    @Test
    void rejectsTokenThatFailsValidation() throws Exception {
        when(authTokenService.getUserIdByToken(TOKEN))
                .thenThrow(new CustomException(GlobalErrorCode.UNAUTHORIZED));

        mockMvc.perform(get("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COMMON401"));
        verifyNoInteractions(userService);
    }

    @Test
    void rejectsMissingAuthenticatedUser() throws Exception {
        when(authTokenService.getUserIdByToken(TOKEN)).thenReturn(42L);
        when(userService.getUser(42L))
                .thenThrow(new CustomException(GlobalErrorCode.UNAUTHORIZED));

        mockMvc.perform(get("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COMMON401"));
    }

    @Test
    void returnsCommon500WithoutExposingDatabaseDetails() throws Exception {
        when(authTokenService.getUserIdByToken(TOKEN)).thenReturn(42L);
        when(userService.getUser(42L))
                .thenThrow(new DataAccessResourceFailureException("테스트용 내부 DB 오류"));

        mockMvc.perform(get("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("COMMON500"))
                .andExpect(jsonPath("$.message").value("서버 내부 오류가 발생했습니다."))
                .andExpect(jsonPath("$.data").value(nullValue()));
    }
}