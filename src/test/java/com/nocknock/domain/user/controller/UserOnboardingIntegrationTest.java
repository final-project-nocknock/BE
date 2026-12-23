package com.nocknock.domain.user.controller;

import com.nocknock.domain.auth.repository.AuthTokenRepository;
import com.nocknock.domain.user.entity.User;
import com.nocknock.domain.user.repository.UserRepository;
import com.nocknock.security.token.TokenProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(properties = {
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:db/01_erdcloud_import.sql,classpath:db/02_mysql_constraints.sql,classpath:db/03_auth_tokens.sql",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.jpa.show-sql=false",
        "spring.jpa.open-in-view=false"
})
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class UserOnboardingIntegrationTest {

    private static final String PATH = "/api/v1/users/me/onboarding";
    private static final Instant BASE_TIME = Instant.parse("2026-12-21T03:00:00.123456Z");

    @Container
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4")
            .withDatabaseName("nocknock_onboarding_test");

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

    @Autowired
    private DataSource dataSource;

    @MockitoBean
    private Clock clock;

    private final AtomicReference<Instant> testTime = new AtomicReference<>(BASE_TIME);

    @BeforeEach
    void prepareTestDatabaseAndTime() {
        testTime.set(BASE_TIME);
        when(clock.instant()).thenAnswer(invocation -> testTime.get());
        authTokenRepository.deleteAllInBatch();
        userRepository.deleteAllInBatch();
    }

    @Test
    void persistsServerCompletionTimeAndReadsItInAnotherRequest() throws Exception {
        JsonNode signup = signup("user@example.com");
        long userId = userId(signup);
        String token = token(signup);
        assertNull(storedUser(userId).getOnboardingCompletedAt());
        me(token).andExpect(jsonPath("$.data.onboardingCompleted").value(false));

        Instant completionTime = BASE_TIME.plusSeconds(60).plusNanos(789);
        Instant expected = completionTime.truncatedTo(ChronoUnit.MICROS);
        testTime.set(completionTime);
        JsonNode response = readCompleted(onboard(token));

        assertEquals(userId, response.path("userId").longValue());
        assertEquals(expected, completedAt(response));
        assertEquals(LocalDateTime.ofInstant(expected, ZoneOffset.UTC),
                storedUser(userId).getOnboardingCompletedAt());
        assertEquals(LocalDateTime.ofInstant(expected, ZoneOffset.UTC),
                storedOnboardingTimeWithJdbc(userId));
        me(token)
                .andExpect(jsonPath("$.data.onboardingCompleted").value(true))
                .andExpect(jsonPath("$.data.onboardingCompletedAt").value(expected.toString()));
        assertEquals(1L, userRepository.count());
        assertEquals(1L, authTokenRepository.count());
    }

    @Test
    void preservesFirstCompletionAndUpdateTimeOnRepeatedRequests() throws Exception {
        JsonNode signup = signup("user@example.com");
        String token = token(signup);
        long userId = userId(signup);
        testTime.set(BASE_TIME.plusSeconds(60));
        JsonNode first = readCompleted(onboard(token));
        LocalDateTime firstUpdateTime = storedUser(userId).getUpdatedAt();

        testTime.set(BASE_TIME.plusSeconds(3600));
        JsonNode second = readCompleted(onboard(token));

        assertEquals(completedAt(first), completedAt(second));
        User stored = storedUser(userId);
        assertEquals(LocalDateTime.ofInstant(completedAt(first), ZoneOffset.UTC),
                stored.getOnboardingCompletedAt());
        assertEquals(firstUpdateTime, stored.getUpdatedAt());
        me(token).andExpect(jsonPath("$.data.onboardingCompletedAt")
                .value(completedAt(first).toString()));
    }

    @Test
    void changesOnlyAuthenticatedUserAndIgnoresRequestedUserAndTime() throws Exception {
        JsonNode first = signup("first@example.com");
        JsonNode second = signup("second@example.com");
        testTime.set(BASE_TIME.plusSeconds(60));

        JsonNode response = readCompleted(mockMvc.perform(patch(PATH)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(first))
                .param("userId", Long.toString(userId(second)))
                .param("onboardingCompletedAt", "2000-01-01T00:00:00Z")));

        assertEquals(userId(first), response.path("userId").longValue());
        assertEquals(BASE_TIME.plusSeconds(60), completedAt(response));
        assertNotNull(storedUser(userId(first)).getOnboardingCompletedAt());
        assertNull(storedUser(userId(second)).getOnboardingCompletedAt());
        me(token(second)).andExpect(jsonPath("$.data.onboardingCompleted").value(false));
    }

    @ParameterizedTest(name = "인증 실패: {0}")
    @ValueSource(strings = {"missing", "malformed", "unknown", "expired", "revoked", "queryOnly"})
    void rejectsInvalidAuthenticationWithoutChangingUser(String scenario) throws Exception {
        JsonNode signup = signup("user@example.com");
        String token = token(signup);
        var request = patch(PATH);

        switch (scenario) {
            case "missing" -> { }
            case "malformed" -> request.header(HttpHeaders.AUTHORIZATION, "Bearer invalid");
            case "unknown" -> request.header(HttpHeaders.AUTHORIZATION, "Bearer " + "A".repeat(43));
            case "expired" -> {
                testTime.set(Instant.parse(signup.path("expiresAt").asString()));
                request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
            }
            case "revoked" -> {
                new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                    var stored = authTokenRepository.findByTokenHash(
                            tokenProvider.createTokenHash(token)).orElseThrow();
                    stored.revoke(LocalDateTime.ofInstant(BASE_TIME, ZoneOffset.UTC));
                });
                request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
            }
            case "queryOnly" -> request.param("accessToken", token);
            default -> throw new IllegalArgumentException("알 수 없는 테스트 시나리오");
        }

        assertUnauthorized(mockMvc.perform(request));
        assertNull(storedUser(userId(signup)).getOnboardingCompletedAt());
        assertEquals(1L, userRepository.count());
        assertEquals(1L, authTokenRepository.count());
    }

    @Test
    void serializesConcurrentCompletionRequestsAndPreservesFirstTimestamp() throws Exception {
        JsonNode signup = signup("user@example.com");
        String token = token(signup);
        long userId = userId(signup);
        Instant firstTime = BASE_TIME.plusSeconds(60);
        Instant secondTime = BASE_TIME.plusSeconds(120);
        var firstHasLock = new CountDownLatch(1);
        var releaseFirst = new CountDownLatch(1);
        var secondEnteredAuthentication = new CountDownLatch(1);
        var firstPaused = new AtomicBoolean();
        var requestTime = new ThreadLocal<Instant>();
        var executor = Executors.newFixedThreadPool(2);

        // 인증 검증의 읽기 트랜잭션은 통과시키고,
        // 첫 완료 요청이 사용자 행을 조회한 뒤 쓰기 트랜잭션에서 잠시 대기합니다.
        when(clock.instant()).thenAnswer(invocation -> {
            Instant current = requestTime.get();
            if (secondTime.equals(current)
                    && TransactionSynchronizationManager.isActualTransactionActive()
                    && TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
                secondEnteredAuthentication.countDown();
            }
            if (firstTime.equals(current)
                    && TransactionSynchronizationManager.isActualTransactionActive()
                    && !TransactionSynchronizationManager.isCurrentTransactionReadOnly()
                    && firstPaused.compareAndSet(false, true)) {
                firstHasLock.countDown();
                if (!releaseFirst.await(30, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("첫 요청 대기 시간이 초과됐습니다.");
                }
            }
            return current == null ? testTime.get() : current;
        });

        try {
            var first = executor.submit(() -> {
                requestTime.set(firstTime);
                try {
                    return readCompleted(onboard(token));
                } finally {
                    requestTime.remove();
                }
            });
            assertTrue(firstHasLock.await(15, TimeUnit.SECONDS),
                    "첫 요청이 사용자 조회를 마쳐야 합니다.");

            // 별도 DB 연결의 NOWAIT 조회로 실제 MySQL 행 잠금을 확인합니다.
            assertUserRowIsLocked(userId);

            var second = executor.submit(() -> {
                requestTime.set(secondTime);
                try {
                    return readCompleted(onboard(token));
                } finally {
                    requestTime.remove();
                }
            });
            assertTrue(secondEnteredAuthentication.await(15, TimeUnit.SECONDS),
                    "첫 요청이 끝나기 전에 두 번째 요청이 실제 인증 단계에 진입해야 합니다.");
            releaseFirst.countDown();

            JsonNode firstResponse = first.get(20, TimeUnit.SECONDS);
            JsonNode secondResponse = second.get(20, TimeUnit.SECONDS);
            assertEquals(firstTime, completedAt(firstResponse));
            assertEquals(firstTime, completedAt(secondResponse));
            assertEquals(LocalDateTime.ofInstant(firstTime, ZoneOffset.UTC),
                    storedUser(userId).getOnboardingCompletedAt());
            me(token).andExpect(jsonPath("$.data.onboardingCompletedAt").value(firstTime.toString()));
        } finally {
            releaseFirst.countDown();
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(20, TimeUnit.SECONDS),
                    "동시 요청 작업이 종료되어야 합니다.");
        }
    }

    private void assertUserRowIsLocked(long userId) throws Exception {
        try (var connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try (var statement = connection.prepareStatement(
                    "SELECT id FROM users WHERE id = ? FOR UPDATE NOWAIT")) {
                statement.setLong(1, userId);
                SQLException exception = assertThrows(SQLException.class, () -> {
                    try (var ignored = statement.executeQuery()) {
                        // 잠금이 없다면 조회가 성공하여 테스트가 실패합니다.
                    }
                });
                assertEquals(3572, exception.getErrorCode(),
                        "MySQL의 NOWAIT 잠금 충돌 오류여야 합니다.");
            } finally {
                connection.rollback();
            }
        }
    }

    private LocalDateTime storedOnboardingTimeWithJdbc(long userId) throws Exception {
        try (var connection = dataSource.getConnection();
             var statement = connection.prepareStatement(
                     "SELECT onboarding_completed_at FROM users WHERE id = ?")) {
            statement.setLong(1, userId);
            try (var row = statement.executeQuery()) {
                assertTrue(row.next());
                return row.getObject(1, LocalDateTime.class);
            }
        }
    }

    private JsonNode signup(String email) throws Exception {
        String body = objectMapper.writeValueAsString(Map.of(
                "email", email, "password", "Example123!"));
        var result = mockMvc.perform(post("/api/v1/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
    }

    private ResultActions onboard(String token) throws Exception {
        return mockMvc.perform(patch(PATH)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    private ResultActions me(String token) throws Exception {
        return mockMvc.perform(get("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("COMMON200"));
    }

    private JsonNode readCompleted(ResultActions actions) throws Exception {
        var result = actions.andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.code").value("COMMON200"))
                .andExpect(jsonPath("$.data.onboardingCompleted").value(true))
                .andExpect(jsonPath("$.data.password").doesNotExist())
                .andExpect(jsonPath("$.data.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.data.tokenHash").doesNotExist())
                .andExpect(jsonPath("$.data.accessToken").doesNotExist())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
    }

    private User storedUser(long userId) {
        return userRepository.findById(userId).orElseThrow();
    }

    private long userId(JsonNode signup) {
        return signup.path("user").path("userId").longValue();
    }

    private String token(JsonNode signup) {
        return signup.path("accessToken").asString();
    }

    private Instant completedAt(JsonNode response) {
        return Instant.parse(response.path("onboardingCompletedAt").asString());
    }

    private void assertUnauthorized(ResultActions actions) throws Exception {
        actions.andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(jsonPath("$.code").value("COMMON401"))
                .andExpect(jsonPath("$.data").value(nullValue()));
    }
}