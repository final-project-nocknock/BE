package com.nocknock.global.health;

import com.nocknock.domain.auth.service.AuthTokenService;
import com.nocknock.global.config.CorsConfig;
import com.nocknock.global.config.SecurityConfig;
import com.nocknock.global.exception.CustomException;
import com.nocknock.global.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(HealthController.class)
@ContextConfiguration(classes = {
        HealthController.class,
        SecurityConfig.class,
        GlobalExceptionHandler.class,
        CorsConfig.class
})
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
class HealthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthTokenService authTokenService;

    @MockitoBean
    private HealthService healthService;

    @Test
    void returnsLivenessWithoutAuthenticationOrReadinessCheck()
            throws Exception {
        mockMvc.perform(get("/api/v1/health/live"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.code").value("COMMON200"))
                .andExpect(jsonPath("$.message")
                        .value("요청이 성공적으로 처리되었습니다."))
                .andExpect(jsonPath("$.data.status").value("UP"));

        verifyNoInteractions(
                authTokenService,
                healthService
        );
    }

    @Test
    void returnsReadinessWithoutAuthentication()
            throws Exception {
        when(healthService.getReadiness())
                .thenReturn(new HealthResponse("UP"));

        mockMvc.perform(get("/api/v1/health/ready"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.code").value("COMMON200"))
                .andExpect(jsonPath("$.message")
                        .value("요청이 성공적으로 처리되었습니다."))
                .andExpect(jsonPath("$.data.status").value("UP"));

        verify(healthService).getReadiness();
        verifyNoInteractions(authTokenService);
    }

    @Test
    void returns503WhenServiceIsNotReady()
            throws Exception {
        when(healthService.getReadiness())
                .thenThrow(new CustomException(
                        HealthErrorCode.NOT_READY
                ));

        mockMvc.perform(get("/api/v1/health/ready"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("INFRA503"))
                .andExpect(jsonPath("$.message")
                        .value("현재 요청을 처리할 준비가 되지 않았습니다."))
                .andExpect(jsonPath("$.data").value(nullValue()))
                .andExpect(jsonPath("$.stackTrace").doesNotExist())
                .andExpect(jsonPath("$.exception").doesNotExist());

        verify(healthService).getReadiness();
        verifyNoInteractions(authTokenService);
    }

    @Test
    void returns500WithoutExposingUnexpectedErrorDetails()
            throws Exception {
        when(healthService.getReadiness())
                .thenThrow(new IllegalStateException(
                        "internal-host.example:3306 private-detail"
                ));

        mockMvc.perform(get("/api/v1/health/ready"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("COMMON500"))
                .andExpect(jsonPath("$.message")
                        .value("서버 내부 오류가 발생했습니다."))
                .andExpect(jsonPath("$.data").value(nullValue()))
                .andExpect(content().string(
                        not(containsString("internal-host.example"))
                ))
                .andExpect(content().string(
                        not(containsString("private-detail"))
                ));

        verifyNoInteractions(authTokenService);
    }

    @Test
    void keepsUserApiProtected()
            throws Exception {
        mockMvc.perform(get("/api/v1/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("COMMON401"));

        verifyNoInteractions(
                authTokenService,
                healthService
        );
    }

    @Test
    void skipsTokenValidationForPublicHealthEndpoints()
            throws Exception {
        when(healthService.getReadiness())
                .thenReturn(new HealthResponse("UP"));

        mockMvc.perform(get("/api/v1/health/live")
                        .header(
                                HttpHeaders.AUTHORIZATION,
                                "Bearer invalid"
                        ))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("UP"));

        mockMvc.perform(get("/api/v1/health/ready")
                        .header(
                                HttpHeaders.AUTHORIZATION,
                                "Bearer invalid"
                        ))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("UP"));

        verify(healthService).getReadiness();
        verifyNoInteractions(authTokenService);
    }
}