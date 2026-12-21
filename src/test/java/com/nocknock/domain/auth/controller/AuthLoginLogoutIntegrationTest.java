package com.nocknock.domain.auth.controller;

import com.nocknock.domain.auth.entity.AuthToken;
import com.nocknock.domain.auth.repository.AuthTokenRepository;
import com.nocknock.domain.user.repository.UserRepository;
import com.nocknock.security.token.TokenProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.stream.Stream;

import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(properties = {
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:db/01_erdcloud_import.sql,classpath:db/02_mysql_constraints.sql,classpath:db/03_auth_tokens.sql",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.jpa.show-sql=false"
})
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class AuthLoginLogoutIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-20T09:00:00.123456Z");
    private static final LocalDateTime NOW_UTC = LocalDateTime.ofInstant(NOW, ZoneOffset.UTC);
    private static final String PASSWORD = " Example123! ";

    @Container
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4")
            .withDatabaseName("nocknock_login_logout_test");

    @DynamicPropertySource
    static void configureDatabase(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("spring.datasource.driver-class-name", MYSQL::getDriverClassName);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private AuthTokenRepository authTokenRepository;

    @Autowired
    private TokenProvider tokenProvider;

    @MockitoBean
    private Clock clock;

    @BeforeEach
    void prepareTestDatabaseAndTime() {
        when(clock.instant()).thenReturn(NOW);
        authTokenRepository.deleteAllInBatch();
        userRepository.deleteAllInBatch();
    }

    @Test
    void logsInAndRevokesOnlyCurrentTokenWhileKeepingOtherTokensUsable() throws Exception {
        JsonNode signup = signup();
        long userId = signup.path("user").path("userId").longValue();
        JsonNode first = login("  USER@Example.COM  ", PASSWORD);
        JsonNode second = login("user@example.com", PASSWORD);
        String firstToken = first.path("accessToken").asString();
        String secondToken = second.path("accessToken").asString();
        String signupToken = signup.path("accessToken").asString();

        assertTrue(!firstToken.equals(secondToken), "로그인마다 별도의 토큰을 발급해야 합니다.");
        assertEquals(userId, first.path("user").path("userId").longValue());
        assertEquals(userId, second.path("user").path("userId").longValue());
        assertStoredLoginToken(first, userId);
        assertStoredLoginToken(second, userId);
        assertEquals(1L, userRepository.count());
        assertEquals(3L, authTokenRepository.count());
        assertOwnInformation(firstToken, userId);
        assertOwnInformation(secondToken, userId);

        mockMvc.perform(post("/api/v1/auth/logout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + firstToken)
                        .param("accessToken", secondToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.code").value("COMMON200"))
                .andExpect(jsonPath("$.data").value(nullValue()));

        // 요청 트랜잭션 종료 후 새 Repository 조회로 DB 반영을 확인합니다.
        assertEquals(NOW_UTC, storedToken(firstToken).getRevokedAt());
        assertNull(storedToken(secondToken).getRevokedAt());
        assertNull(storedToken(signupToken).getRevokedAt());
        assertUnauthorized(me(firstToken));
        assertUnauthorized(logout(firstToken));
        assertEquals(NOW_UTC, storedToken(firstToken).getRevokedAt());
        assertOwnInformation(secondToken, userId);
        assertOwnInformation(signupToken, userId);
        assertEquals(1L, userRepository.count());
        assertEquals(3L, authTokenRepository.count());
    }

    @ParameterizedTest(name = "invalid credentials case {index}")
    @MethodSource("invalidCredentials")
    void rejectsInvalidCredentialsWithoutCreatingAnotherToken(
            String email, String password
    ) throws Exception {
        JsonNode signup = signup();

        loginRequest(email, password)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("AUTH401"))
                .andExpect(jsonPath("$.message")
                        .value("이메일이나 비밀번호가 맞지 않습니다."))
                .andExpect(jsonPath("$.data").value(nullValue()));

        assertEquals(1L, userRepository.count());
        assertEquals(1L, authTokenRepository.count());
        assertOwnInformation(
                signup.path("accessToken").asString(),
                signup.path("user").path("userId").longValue()
        );
    }

    private static Stream<Arguments> invalidCredentials() {
        return Stream.of(
                Arguments.of("missing@example.com", PASSWORD),
                // 앞뒤 공백을 제거한 비밀번호는 가입 당시 비밀번호와 다릅니다.
                Arguments.of("user@example.com", "Example123!")
        );
    }

    @Test
    void logsInAgainEvenWhenRequestContainsRevokedBearerToken() throws Exception {
        signup();
        JsonNode first = login("user@example.com", PASSWORD);
        String oldToken = first.path("accessToken").asString();
        logout(oldToken).andExpect(status().isOk());

        String body = credentials("user@example.com", PASSWORD);
        JsonNode next = readAuthData(mockMvc.perform(post("/api/v1/auth/login")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + oldToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)));
        String nextToken = next.path("accessToken").asString();

        assertTrue(!oldToken.equals(nextToken), "재로그인 시 새 토큰을 발급해야 합니다.");
        assertNotNull(storedToken(oldToken).getRevokedAt());
        assertNull(storedToken(nextToken).getRevokedAt());
        assertUnauthorized(me(oldToken));
        assertOwnInformation(nextToken, next.path("user").path("userId").longValue());
        assertEquals(1L, userRepository.count());
        assertEquals(3L, authTokenRepository.count());
    }

    @Test
    void rejectsLogoutAtExpirationWithoutChangingStoredToken() throws Exception {
        signup();
        JsonNode login = login("user@example.com", PASSWORD);
        String token = login.path("accessToken").asString();
        when(clock.instant()).thenReturn(Instant.parse(login.path("expiresAt").asString()));

        assertUnauthorized(logout(token));
        assertUnauthorized(me(token));
        assertNull(storedToken(token).getRevokedAt());
        assertEquals(2L, authTokenRepository.count());
    }

    @Test
    void rejectsLogoutWithoutAuthorizationHeaderWithoutRevokingTokens() throws Exception {
        signup();
        JsonNode login = login("user@example.com", PASSWORD);
        String token = login.path("accessToken").asString();

        assertUnauthorized(mockMvc.perform(post("/api/v1/auth/logout")
                .param("accessToken", token)));

        assertNull(storedToken(token).getRevokedAt());
        assertOwnInformation(token, login.path("user").path("userId").longValue());
        assertEquals(2L, authTokenRepository.count());
    }

    private JsonNode signup() throws Exception {
        return readAuthData(mockMvc.perform(post("/api/v1/auth/signup")
                .contentType(MediaType.APPLICATION_JSON)
                .content(credentials("user@example.com", PASSWORD))));
    }

    private JsonNode login(String email, String password) throws Exception {
        return readAuthData(loginRequest(email, password));
    }

    private ResultActions loginRequest(String email, String password) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(credentials(email, password)));
    }

    private String credentials(String email, String password) {
        return objectMapper.writeValueAsString(Map.of("email", email, "password", password));
    }

    private JsonNode readAuthData(ResultActions actions) throws Exception {
        var result = actions.andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.code").value("COMMON200"))
                .andExpect(jsonPath("$.data.user.password").doesNotExist())
                .andExpect(jsonPath("$.data.user.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.data.user.tokenHash").doesNotExist())
                .andExpect(jsonPath("$.data.tokenHash").doesNotExist())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
    }

    private AuthToken storedToken(String token) {
        return authTokenRepository.findByTokenHash(tokenProvider.createTokenHash(token))
                .orElseThrow();
    }

    private void assertStoredLoginToken(JsonNode data, long userId) {
        String rawToken = data.path("accessToken").asString();
        AuthToken stored = storedToken(rawToken);
        Instant expectedExpiration = NOW.plus(Duration.ofDays(30));

        assertTrue(rawToken.matches("[A-Za-z0-9_-]{43}"), "발급 토큰 형식이 맞아야 합니다.");
        assertEquals("Bearer", data.path("tokenType").asString());
        assertEquals(2_592_000L, data.path("expiresIn").longValue());
        assertEquals(expectedExpiration, Instant.parse(data.path("expiresAt").asString()));
        assertEquals(userId, stored.getUser().getId().longValue());
        assertEquals(tokenProvider.createTokenHash(rawToken), stored.getTokenHash());
        assertEquals(LocalDateTime.ofInstant(expectedExpiration, ZoneOffset.UTC),
                stored.getExpiresAt());
        assertNull(stored.getRevokedAt());
    }

    private ResultActions me(String token) throws Exception {
        return mockMvc.perform(get("/api/v1/users/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    private ResultActions logout(String token) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/logout")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    private void assertOwnInformation(String token, long userId) throws Exception {
        me(token).andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("COMMON200"))
                .andExpect(jsonPath("$.data.userId").value(userId))
                .andExpect(jsonPath("$.data.email").value("user@example.com"))
                .andExpect(jsonPath("$.data.password").doesNotExist())
                .andExpect(jsonPath("$.data.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.data.tokenHash").doesNotExist())
                .andExpect(jsonPath("$.data.accessToken").doesNotExist());
    }

    private void assertUnauthorized(ResultActions actions) throws Exception {
        actions.andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("COMMON401"))
                .andExpect(jsonPath("$.data").value(nullValue()));
    }
}