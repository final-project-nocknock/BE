package com.nocknock.security.filter;

import com.nocknock.domain.auth.service.AuthTokenService;
import com.nocknock.global.exception.CustomException;
import com.nocknock.global.exception.GlobalErrorCode;
import com.nocknock.security.handler.SecurityResponseWriter;
import com.nocknock.security.principal.AuthenticatedUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import tools.jackson.databind.json.JsonMapper;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class BearerAuthenticationFilterTest {

    private static final String TOKEN = "A".repeat(43);
    private final AuthTokenService service = mock(AuthTokenService.class);
    private final JsonMapper mapper = JsonMapper.builder().build();
    private final BearerAuthenticationFilter filter =
            new BearerAuthenticationFilter(
                    service,
                    new SecurityResponseWriter(mapper),
                    request -> false
            );

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void continuesWithoutAuthenticationWhenHeaderIsAbsent() throws Exception {
        AtomicBoolean called = new AtomicBoolean();
        filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(),
                (request, response) -> {
                    called.set(true);
                    assertNull(SecurityContextHolder.getContext().getAuthentication());
                });
        assertTrue(called.get());
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Bearer ", "bearer ", "BEARER   "})
    void setsPrincipalWithoutKeepingTokenCredentials(String prefix) throws Exception {
        when(service.getUserIdByToken(TOKEN)).thenReturn(42L);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(HttpHeaders.AUTHORIZATION, prefix + TOKEN);

        AtomicBoolean called = new AtomicBoolean();
        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> {
            called.set(true);
            var authentication = SecurityContextHolder.getContext().getAuthentication();
            assertTrue(authentication.isAuthenticated());
            assertEquals(new AuthenticatedUser(42L), authentication.getPrincipal());
            assertNull(authentication.getCredentials());
        });
        assertTrue(called.get());
    }

    @ParameterizedTest(name = "잘못된 인증 헤더 {index}")
    @ValueSource(strings = {"", "Basic abc", "Bearer", "Bearer ", "Bearer invalid", "Bearer a,b"})
    void rejectsMalformedHeader(String header) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(HttpHeaders.AUTHORIZATION, header);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean called = new AtomicBoolean();

        filter.doFilter(request, response, (req, res) -> called.set(true));

        assertFalse(called.get());
        assertEquals(401, response.getStatus());
        assertEquals("COMMON401", mapper.readTree(response.getContentAsString()).path("code").asString());
        assertEquals("Bearer", response.getHeader(HttpHeaders.WWW_AUTHENTICATE));
        verifyNoInteractions(service);
    }

    @Test
    void rejectsMultipleAuthorizationHeaders() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN);
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {
            throw new AssertionError("중복 인증 헤더는 다음 필터로 전달하면 안 됩니다.");
        });

        assertEquals(401, response.getStatus());
        verifyNoInteractions(service);
    }

    @Test
    void convertsTokenValidationFailureToCommon401() throws Exception {
        when(service.getUserIdByToken(TOKEN))
                .thenThrow(new CustomException(GlobalErrorCode.UNAUTHORIZED));
        MockHttpServletResponse response = invokeWithToken();

        assertEquals(401, response.getStatus());
        assertEquals("COMMON401", mapper.readTree(response.getContentAsString()).path("code").asString());
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void returnsCommon500ForDatabaseFailure() throws Exception {
        when(service.getUserIdByToken(TOKEN))
                .thenThrow(new DataAccessResourceFailureException("테스트용 DB 연결 실패"));
        MockHttpServletResponse response = invokeWithToken();

        assertEquals(500, response.getStatus());
        assertEquals("COMMON500", mapper.readTree(response.getContentAsString()).path("code").asString());
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    private MockHttpServletResponse invokeWithToken() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN);
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> {
            throw new AssertionError("인증 실패 시 다음 필터로 전달하면 안 됩니다.");
        });
        return response;
    }
}