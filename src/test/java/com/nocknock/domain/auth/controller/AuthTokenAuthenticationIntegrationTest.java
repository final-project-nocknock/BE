package com.nocknock.domain.auth.controller;

import com.nocknock.domain.auth.entity.AuthToken;
import com.nocknock.domain.auth.repository.AuthTokenRepository;
import com.nocknock.domain.user.repository.UserRepository;
import com.nocknock.security.token.TokenProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Map;

import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
class AuthTokenAuthenticationIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-19T09:00:00.123456Z");

    @Container
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4")
            .withDatabaseName("nocknock_token_test");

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

    @Autowired
    private PlatformTransactionManager transactionManager;

    @MockitoBean
    private Clock clock;

    @BeforeEach
    void prepareTestDatabaseAndTime() {
        when(clock.instant()).thenReturn(NOW);
        authTokenRepository.deleteAllInBatch();
        userRepository.deleteAllInBatch();
    }

    @Test
    void signsUpAndReadsOwnInformationUsingIssuedToken() throws Exception {
        JsonNode signup = signup("user@example.com");
        String token = signup.path("accessToken").asString();
        long userId = signup.path("user").path("userId").longValue();

        me(token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.code").value("COMMON200"))
                .andExpect(jsonPath("$.data.userId").value(userId))
                .andExpect(jsonPath("$.data.email").value("user@example.com"))
                .andExpect(jsonPath("$.data.onboardingCompleted").value(false))
                .andExpect(jsonPath("$.data.onboardingCompletedAt").value(nullValue()))
                .andExpect(jsonPath("$.data.createdAt").value(signup.path("user").path("createdAt").asString()))
                .andExpect(jsonPath("$.data.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.data.tokenHash").doesNotExist())
                .andExpect(jsonPath("$.data.accessToken").doesNotExist());

        assertEquals(1L, userRepository.count());
        assertEquals(1L, authTokenRepository.count());
        assertUnauthorized(mockMvc.perform(get("/api/v1/users/me")));
    }

    @Test
    void usesAuthenticatedIdentityEvenWhenAnotherUserIdIsRequested() throws Exception {
        JsonNode first = signup("first@example.com");
        JsonNode second = signup("second@example.com");
        long firstId = first.path("user").path("userId").longValue();
        long secondId = second.path("user").path("userId").longValue();
        assertNotEquals(firstId, secondId);

        mockMvc.perform(get("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + first.path("accessToken").asString())
                        .param("userId", Long.toString(secondId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.userId").value(firstId))
                .andExpect(jsonPath("$.data.email").value("first@example.com"));
    }

    @Test
    void acceptsJustBeforeExpirationAndRejectsAtAndAfterExpiration() throws Exception {
        JsonNode signup = signup("user@example.com");
        String token = signup.path("accessToken").asString();
        Instant expiresAt = Instant.parse(signup.path("expiresAt").asString());

        when(clock.instant()).thenReturn(expiresAt.minusNanos(1_000));
        me(token).andExpect(status().isOk());

        when(clock.instant()).thenReturn(expiresAt);
        assertUnauthorized(me(token));

        when(clock.instant()).thenReturn(expiresAt.plusSeconds(1));
        assertUnauthorized(me(token));
    }

    @Test
    void blocksPersistentlyRevokedTokenWithoutAffectingAnotherUser() throws Exception {
        JsonNode first = signup("first@example.com");
        JsonNode second = signup("second@example.com");
        String firstToken = first.path("accessToken").asString();
        String secondToken = second.path("accessToken").asString();
        String hash = tokenProvider.createTokenHash(firstToken);

        me(firstToken).andExpect(status().isOk());

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            AuthToken token = authTokenRepository.findByTokenHash(hash).orElseThrow();
            token.revoke(LocalDateTime.ofInstant(NOW, ZoneOffset.UTC));
            authTokenRepository.saveAndFlush(token);
        });

        assertTrue(authTokenRepository.findByTokenHash(hash).orElseThrow().isRevoked());
        assertUnauthorized(me(firstToken));

        me(secondToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.email").value("second@example.com"));
    }

    @Test
    void rejectsChangedTokenWhileOriginalTokenRemainsValid() throws Exception {
        JsonNode signup = signup("user@example.com");
        String original = signup.path("accessToken").asString();
        char replacement = original.charAt(0) == 'A' ? 'B' : 'A';
        String changed = replacement + original.substring(1);

        assertUnauthorized(me(changed));
        me(original).andExpect(status().isOk());
    }

    @Test
    void doesNotAuthenticateUsingTokenInQueryParameter() throws Exception {
        JsonNode signup = signup("user@example.com");

        assertUnauthorized(mockMvc.perform(get("/api/v1/users/me")
                .param("access_token", signup.path("accessToken").asString())));
    }

    private JsonNode signup(String email) throws Exception {
        String body = objectMapper.writeValueAsString(Map.of(
                "email", email,
                "password", "Example123!"
        ));
        var result = mockMvc.perform(post("/api/v1/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();

        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
    }

    private ResultActions me(String token) throws Exception {
        return mockMvc.perform(get("/api/v1/users/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    private void assertUnauthorized(ResultActions actions) throws Exception {
        actions.andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("COMMON401"))
                .andExpect(jsonPath("$.data").value(nullValue()))
                .andExpect(jsonPath("$.stackTrace").doesNotExist());
    }
}