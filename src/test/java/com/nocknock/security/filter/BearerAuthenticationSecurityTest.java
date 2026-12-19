package com.nocknock.security.filter;

import com.nocknock.domain.auth.service.AuthTokenService;
import com.nocknock.global.config.CorsConfig;
import com.nocknock.global.config.SecurityConfig;
import com.nocknock.security.principal.AuthenticatedUser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(BearerAuthenticationSecurityTest.TestEndpoint.class)
@ContextConfiguration(classes = {
        BearerAuthenticationSecurityTest.TestEndpoint.class,
        SecurityConfig.class, CorsConfig.class
})
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
class BearerAuthenticationSecurityTest {

    private static final String TOKEN = "A".repeat(43);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthTokenService authTokenService;

    @Test
    void authenticatesCurrentRequestAndDoesNotCarryAuthenticationToNextRequest() throws Exception {
        when(authTokenService.getUserIdByToken(TOKEN)).thenReturn(42L);

        mockMvc.perform(get("/__test/authenticated-user")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(42));

        mockMvc.perform(get("/__test/authenticated-user"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COMMON401"));
    }

    @Test
    void doesNotAcceptTokenFromQueryParameter() throws Exception {
        mockMvc.perform(get("/__test/authenticated-user")
                        .param("access_token", TOKEN))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(authTokenService);
    }

    @RestController
    static class TestEndpoint {
        @GetMapping("/__test/authenticated-user")
        Map<String, Long> currentUser(@AuthenticationPrincipal AuthenticatedUser user) {
            return Map.of("userId", user.userId());
        }
    }
}