package com.nocknock.domain.criteria.controller;

import com.nocknock.domain.criteria.dto.request.UpdateCriteriaRequest;
import com.nocknock.domain.criteria.repository.CriteriaRepository;
import com.nocknock.domain.criteria.service.CriteriaService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SuppressWarnings("SqlResolve")
@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(properties = {
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations="
                + "classpath:db/01_erdcloud_import.sql,"
                + "classpath:db/02_mysql_constraints.sql,"
                + "classpath:db/03_auth_tokens.sql",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.jpa.show-sql=false",
        "spring.jpa.open-in-view=false",
        "spring.datasource.hikari.maximum-pool-size=6",
        "spring.datasource.hikari.connection-init-sql="
                + "SET SESSION innodb_lock_wait_timeout = 10"
})
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class CriteriaIntegrationTest {

    private static final String PATH = "/api/v1/criteria";

    @Container
    static final MySQLContainer MYSQL =
            new MySQLContainer("mysql:8.4")
                    .withDatabaseName("nocknock_criteria_test");

    @DynamicPropertySource
    static void configureDatabase(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add(
                "spring.datasource.driver-class-name",
                MYSQL::getDriverClassName
        );
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DataSource dataSource;

    @MockitoSpyBean
    private CriteriaRepository criteriaRepository;

    @MockitoSpyBean
    private CriteriaService criteriaService;

    private Account account;
    private long categoryId;
    private long otherCategoryId;

    @BeforeEach
    void prepareDatabase() throws Exception {
        // 이 클래스 전용 MySQL 컨테이너의 데이터만 정리한다.
        jdbcTemplate.update("DELETE FROM reviews");
        jdbcTemplate.update("DELETE FROM needs");
        jdbcTemplate.update("DELETE FROM criteria_items");
        jdbcTemplate.update("DELETE FROM criteria_sets");
        jdbcTemplate.update("DELETE FROM auth_tokens");
        jdbcTemplate.update("DELETE FROM users");
        jdbcTemplate.update("DELETE FROM categories");

        categoryId = createCategory("테스트 숏패딩");
        otherCategoryId = createCategory("테스트 롱패딩");

        account = signup("criteria@example.com");
    }

    @Test
    void createsCriteriaAndReadsSingleAndListResponses() throws Exception {
        var request = body(
                210000,
                item("AVOID", "큰 로고", "CHIP", 1),
                item("MUST_HAVE", "  거위털 충전재  ", "CHIP", 1),
                item("MUST_HAVE", "가벼운 제품", "CUSTOM", 2)
        );

        JsonNode saved = save(account, categoryId, request);

        assertTrue(saved.path("criteriaSetId").longValue() > 0);
        assertEquals(categoryId, saved.path("categoryId").longValue());
        assertEquals(210000, saved.path("budgetMax").intValue());

        JsonNode items = saved.path("items");

        assertEquals(3, items.size());
        assertEquals(
                "거위털 충전재",
                items.get(0).path("content").asString()
        );
        assertEquals(
                "가벼운 제품",
                items.get(1).path("content").asString()
        );
        assertEquals(
                "큰 로고",
                items.get(2).path("content").asString()
        );

        assertDoesNotThrow(
                () -> Instant.parse(saved.path("updatedAt").asString())
        );

        JsonNode single = readSuccess(
                getSingle(account, categoryId)
        );

        assertEquals(saved, single);

        JsonNode list = readSuccess(getList(account)).path("criteria");

        assertEquals(1, list.size());
        assertEquals(2, list.get(0).path("mustHaveCount").intValue());
        assertEquals(1, list.get(0).path("avoidCount").intValue());
        assertEquals(1L, count("criteria_sets"));
        assertEquals(3L, count("criteria_items"));
    }

    @Test
    void replacesConditionsAndPreservesUnchangedConditionIds()
            throws Exception {
        JsonNode first = save(account, categoryId, body(
                210000,
                custom("유지할 조건", 1),
                custom("삭제할 조건", 2)
        ));

        long setId = first.path("criteriaSetId").longValue();
        long keptId = criterionId(first, "유지할 조건");
        long removedId = criterionId(first, "삭제할 조건");

        JsonNode updated = save(account, categoryId, body(
                190000,
                custom("유지할 조건", 1),
                custom("새 조건", 2)
        ));

        assertEquals(setId, updated.path("criteriaSetId").longValue());
        assertEquals(190000, updated.path("budgetMax").intValue());
        assertEquals(keptId, criterionId(updated, "유지할 조건"));

        assertEquals(
                0L,
                jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM criteria_items WHERE id = ?",
                        Long.class,
                        removedId
                ).longValue()
        );

        JsonNode restored = save(account, categoryId, body(
                190000,
                custom("유지할 조건", 1),
                custom("삭제할 조건", 2)
        ));

        assertNotEquals(removedId, criterionId(restored, "삭제할 조건"));
        assertEquals(1L, count("criteria_sets"));
        assertEquals(2L, count("criteria_items"));
    }

    @Test
    void clearsItemsWhileKeepingCriteriaSetAndBudget() throws Exception {
        JsonNode first = save(account, categoryId, body(
                210000,
                custom("기존 조건", 1)
        ));

        JsonNode cleared = save(
                account,
                categoryId,
                body(180000)
        );

        assertEquals(
                first.path("criteriaSetId").longValue(),
                cleared.path("criteriaSetId").longValue()
        );
        assertEquals(180000, cleared.path("budgetMax").intValue());
        assertEquals(0, cleared.path("items").size());
        assertEquals(1L, count("criteria_sets"));
        assertEquals(0L, count("criteria_items"));

        JsonNode summary = readSuccess(getList(account))
                .path("criteria")
                .get(0);

        assertEquals(0, summary.path("mustHaveCount").intValue());
        assertEquals(0, summary.path("avoidCount").intValue());
    }

    @Test
    void returnsEmptyListAndNotFoundForUnsavedCriteria() throws Exception {
        getList(account)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.criteria").isEmpty());

        assertError(
                getSingle(account, categoryId),
                404,
                "CRITERIA404"
        );

        assertError(
                putCriteria(account, Long.MAX_VALUE, body(1000)),
                404,
                "CATEGORY404"
        );

        assertError(
                getSingle(account, Long.MAX_VALUE),
                404,
                "CATEGORY404"
        );

        assertEquals(0L, count("criteria_sets"));
    }

    @Test
    void returnsOnlySavedCategoriesInCategoryOrder() throws Exception {
        save(account, otherCategoryId, body(150000));
        save(account, categoryId, body(200000));

        getList(account)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.criteria.length()").value(2))
                .andExpect(jsonPath("$.data.criteria[0].categoryId")
                        .value(categoryId))
                .andExpect(jsonPath("$.data.criteria[1].categoryId")
                        .value(otherCategoryId));
    }

    @Test
    void isolatesCriteriaByAuthenticatedUser() throws Exception {
        Account other = signup("other@example.com");

        JsonNode first = save(account, categoryId, body(
                210000,
                custom("첫 사용자 조건", 1)
        ));

        getList(other)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.criteria").isEmpty());

        assertError(
                getSingle(other, categoryId),
                404,
                "CRITERIA404"
        );

        save(other, categoryId, body(
                150000,
                custom("다른 사용자 조건", 1)
        ));

        assertEquals(
                first,
                readSuccess(getSingle(account, categoryId))
        );
        assertEquals(2L, count("criteria_sets"));

        getList(account)
                .andExpect(jsonPath("$.data.criteria.length()").value(1));

        getList(other)
                .andExpect(jsonPath("$.data.criteria.length()").value(1));
    }

    @Test
    void requiresAuthenticationForAllCriteriaEndpoints() throws Exception {
        assertError(
                mockMvc.perform(get(PATH)),
                401,
                "COMMON401"
        );

        assertError(
                mockMvc.perform(get(PATH + "/{categoryId}", categoryId)),
                401,
                "COMMON401"
        );

        assertError(
                mockMvc.perform(
                        put(PATH + "/{categoryId}", categoryId)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        objectMapper.writeValueAsString(
                                                body(1000)
                                        )
                                )
                ),
                401,
                "COMMON401"
        );

        assertEquals(0L, count("criteria_sets"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidRequests")
    void rejectsInvalidCriteriaWithoutChangingStoredData(
            String scenario,
            UpdateCriteriaRequest request,
            String expectedCode
    ) throws Exception {
        save(account, categoryId, body(
                210000,
                custom("기존 조건", 1)
        ));

        DatabaseState before = databaseState();

        assertError(
                putCriteria(account, categoryId, request),
                400,
                expectedCode
        );

        assertEquals(before, databaseState());
    }

    static Stream<Arguments> invalidRequests() {
        List<UpdateCriteriaRequest.Item> sixItems =
                IntStream.rangeClosed(1, 6)
                        .mapToObj(index -> custom("조건" + index, index))
                        .toList();

        return Stream.of(
                Arguments.of(
                        "최소 예산 미만",
                        body(999),
                        "CRITERIA400"
                ),
                Arguments.of(
                        "공백 문구",
                        body(1000, custom("   ", 1)),
                        "CRITERIA400"
                ),
                Arguments.of(
                        "20자를 초과한 문구",
                        body(1000, custom("가".repeat(21), 1)),
                        "CRITERIA400"
                ),
                Arguments.of(
                        "잘못된 조건 종류",
                        body(
                                1000,
                                item("UNKNOWN", "조건", "CUSTOM", 1)
                        ),
                        "CRITERIA400"
                ),
                Arguments.of(
                        "잘못된 입력 출처",
                        body(
                                1000,
                                item("MUST_HAVE", "조건", "UNKNOWN", 1)
                        ),
                        "CRITERIA400"
                ),
                Arguments.of(
                        "종류별 6개 조건",
                        new UpdateCriteriaRequest(1000, sixItems),
                        "CRITERIA400"
                ),
                Arguments.of(
                        "순서가 2부터 시작",
                        body(1000, custom("조건", 2)),
                        "CRITERIA400"
                ),
                Arguments.of(
                        "순서 중복",
                        body(
                                1000,
                                custom("조건1", 1),
                                custom("조건2", 1)
                        ),
                        "CRITERIA400"
                ),
                Arguments.of(
                        "순서 누락",
                        body(
                                1000,
                                custom("조건1", 1),
                                custom("조건2", 3)
                        ),
                        "CRITERIA400"
                ),
                Arguments.of(
                        "공백 정리 후 문구 중복",
                        body(
                                1000,
                                custom("같은 조건", 1),
                                custom(" 같은 조건 ", 2)
                        ),
                        "CRITERIA400_1"
                ),
                Arguments.of(
                        "필수와 제외 사이 문구 중복",
                        body(
                                1000,
                                custom("같은 조건", 1),
                                item("AVOID", "같은 조건", "CUSTOM", 1)
                        ),
                        "CRITERIA400_1"
                ),
                Arguments.of(
                        "추천 칩에 없는 문구",
                        body(
                                1000,
                                item("MUST_HAVE", "없는 칩", "CHIP", 1)
                        ),
                        "CRITERIA400_2"
                ),
                Arguments.of(
                        "추천 칩의 조건 종류 불일치",
                        body(
                                1000,
                                item("AVOID", "거위털 충전재", "CHIP", 1)
                        ),
                        "CRITERIA400_2"
                )
        );
    }

    @Test
    void rejectsMissingRequiredFields() throws Exception {
        assertError(
                mockMvc.perform(
                        put(PATH + "/{categoryId}", categoryId)
                                .header(
                                        HttpHeaders.AUTHORIZATION,
                                        "Bearer " + account.token()
                                )
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {"items":[]}
                                        """)
                ),
                400,
                "COMMON400"
        );

        assertEquals(0L, count("criteria_sets"));
    }

    @Test
    void rollsBackEarlierChangesWhenRealMySqlUniqueConstraintFails()
            throws Exception {
        save(account, categoryId, body(
                210000,
                custom("기존 조건", 1)
        ));

        DatabaseState before = databaseState();

        // Java에서는 다른 문구지만 utf8mb4_unicode_ci에서는 같게 비교된다.
        // 기존 조건 삭제와 첫 INSERT 이후 두 번째 INSERT가 실패한다.
        assertError(
                putCriteria(account, categoryId, body(
                        150000,
                        custom("Same", 1),
                        custom("same", 2)
                )),
                400,
                "CRITERIA400_1"
        );

        assertEquals(before, databaseState());
    }

    @ParameterizedTest(name = "기존 기준 존재: {0}")
    @ValueSource(booleans = {false, true})
    void rollsBackAllWritesWhenDatabaseFailsAfterSaving(
            boolean existingCriteria
    ) throws Exception {
        if (existingCriteria) {
            save(account, categoryId, body(
                    210000,
                    custom("유지할 조건", 1),
                    custom("삭제할 조건", 2)
            ));
        }

        DatabaseState before = databaseState();
        AtomicBoolean actualWritesObserved = new AtomicBoolean();

        doAnswer(invocation -> {
            // 실제 INSERT, UPDATE, DELETE를 먼저 실행한다.
            invocation.callRealMethod();

            assertTrue(
                    TransactionSynchronizationManager
                            .isActualTransactionActive()
            );

            long setId = invocation.getArgument(0);

            int storedBudget = jdbcTemplate.queryForObject(
                    "SELECT budget_max FROM criteria_sets WHERE id = ?",
                    Integer.class,
                    setId
            );

            assertEquals(150000, storedBudget);
            assertNotEquals(before, databaseState());

            actualWritesObserved.set(true);

            // sort_order는 1~5만 허용하므로 실제 CHECK 제약 위반이 발생한다.
            jdbcTemplate.update("""
                    INSERT INTO criteria_items
                        (criteria_set_id, condition_type, content,
                         source, sort_order)
                    VALUES (?, 'MUST_HAVE', '롤백 검증 조건', 'CUSTOM', 0)
                    """,
                    setId
            );

            throw new AssertionError(
                    "CHECK 제약 위반이 발생해야 합니다."
            );
        }).when(criteriaRepository).updateCriteria(
                anyLong(),
                anyInt(),
                anyList(),
                any(LocalDateTime.class)
        );

        assertError(
                putCriteria(account, categoryId, body(
                        150000,
                        custom("유지할 조건", 1),
                        custom("새 조건", 2)
                )),
                500,
                "COMMON500"
        );

        assertTrue(actualWritesObserved.get());
        assertEquals(before, databaseState());

        if (!existingCriteria) {
            assertEquals(0L, count("criteria_sets"));
            assertEquals(0L, count("criteria_items"));
        }
    }

    @ParameterizedTest(name = "기존 기준 존재: {0}")
    @ValueSource(booleans = {false, true})
    void serializesConcurrentSavesWithoutMixingRequests(
            boolean existingCriteria
    ) throws Exception {
        if (existingCriteria) {
            save(account, categoryId, body(
                    210000,
                    custom("초기 조건", 1)
            ));
        }

        var firstHasLock = new CountDownLatch(1);
        var releaseFirst = new CountDownLatch(1);
        var secondEntered = new CountDownLatch(1);
        var paused = new AtomicBoolean();
        var requestRole = new ThreadLocal<String>();

        // 두 번째 요청이 실제 서비스 호출에 진입했는지 확인한다.
        doAnswer(invocation -> {
            if ("second".equals(requestRole.get())) {
                secondEntered.countDown();
            }

            return invocation.callRealMethod();
        }).when(criteriaService).updateCriteria(
                eq(account.userId()),
                eq(categoryId),
                any(UpdateCriteriaRequest.class)
        );

        // 사용자 행 잠금 획득 후 호출되는 Repository에서
        // 첫 번째 요청을 잠시 대기시킨다.
        doAnswer(invocation -> {
            Object result = invocation.callRealMethod();

            if ("first".equals(requestRole.get())
                    && paused.compareAndSet(false, true)) {
                firstHasLock.countDown();

                if (!releaseFirst.await(15, TimeUnit.SECONDS)) {
                    throw new IllegalStateException(
                            "첫 번째 저장 요청의 대기 시간이 초과됐습니다."
                    );
                }
            }

            return result;
        }).when(criteriaRepository).findSetIdForUpdate(
                account.userId(),
                categoryId
        );

        var executor = Executors.newFixedThreadPool(2);

        try {
            var first = executor.submit(() -> {
                requestRole.set("first");

                try {
                    return save(account, categoryId, body(
                            180000,
                            custom("첫 요청 조건", 1)
                    ));
                } finally {
                    requestRole.remove();
                }
            });

            boolean acquired = firstHasLock.await(
                    5,
                    TimeUnit.SECONDS
            );

            if (!acquired && first.isDone()) {
                // 요청이 먼저 실패했다면 원래 오류를 확인한다.
                first.get(1, TimeUnit.SECONDS);
            }

            assertTrue(
                    acquired,
                    "첫 요청이 사용자 행 잠금을 획득해야 합니다."
            );

            // 별도 JDBC 연결로 실제 MySQL 행 잠금도 확인한다.
            assertUserRowIsLocked(account.userId());

            var second = executor.submit(() -> {
                requestRole.set("second");

                try {
                    return save(account, categoryId, body(
                            160000,
                            custom("두 번째 요청 조건", 1)
                    ));
                } finally {
                    requestRole.remove();
                }
            });

            boolean entered = secondEntered.await(
                    5,
                    TimeUnit.SECONDS
            );

            if (!entered && second.isDone()) {
                second.get(1, TimeUnit.SECONDS);
            }

            assertTrue(
                    entered,
                    "첫 요청이 끝나기 전에 두 번째 요청이 진입해야 합니다."
            );

            // 첫 요청의 잠금 해제 전에는 두 번째 요청이 완료되면 안 된다.
            assertThrows(
                    TimeoutException.class,
                    () -> second.get(300, TimeUnit.MILLISECONDS)
            );

            releaseFirst.countDown();

            JsonNode firstResponse = first.get(
                    10,
                    TimeUnit.SECONDS
            );

            JsonNode secondResponse = second.get(
                    10,
                    TimeUnit.SECONDS
            );

            assertEquals(
                    firstResponse.path("criteriaSetId").longValue(),
                    secondResponse.path("criteriaSetId").longValue()
            );

            assertEquals(
                    180000,
                    firstResponse.path("budgetMax").intValue()
            );
            assertEquals(
                    1,
                    firstResponse.path("items").size()
            );
            assertEquals(
                    "첫 요청 조건",
                    firstResponse.path("items").get(0)
                            .path("content").asString()
            );

            assertEquals(
                    160000,
                    secondResponse.path("budgetMax").intValue()
            );
            assertEquals(
                    1,
                    secondResponse.path("items").size()
            );
            assertEquals(
                    "두 번째 요청 조건",
                    secondResponse.path("items").get(0)
                            .path("content").asString()
            );

            // 최종 DB에는 두 번째 요청 전체가 반영되어야 한다.
            assertEquals(
                    secondResponse,
                    readSuccess(getSingle(account, categoryId))
            );

            assertEquals(1L, count("criteria_sets"));
            assertEquals(1L, count("criteria_items"));

        } finally {
            releaseFirst.countDown();
            executor.shutdownNow();

            assertTrue(
                    executor.awaitTermination(15, TimeUnit.SECONDS),
                    "동시 요청 작업이 종료되어야 합니다."
            );
        }
    }

    private void assertUserRowIsLocked(long userId) throws Exception {
        try (var connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);

            try (var statement = connection.prepareStatement("""
                    SELECT id
                    FROM users
                    WHERE id = ?
                    FOR UPDATE NOWAIT
                    """)) {
                statement.setLong(1, userId);

                SQLException exception = assertThrows(
                        SQLException.class,
                        () -> {
                            try (var ignored = statement.executeQuery()) {
                                // 잠금이 없다면 조회가 성공하여 테스트가 실패한다.
                            }
                        }
                );

                assertEquals(
                        3572,
                        exception.getErrorCode(),
                        "MySQL NOWAIT 행 잠금 충돌이어야 합니다."
                );
            } finally {
                connection.rollback();
            }
        }
    }

    private long createCategory(String name) {
        jdbcTemplate.update("""
                INSERT INTO categories
                    (name, recommended_chips, classification_keywords)
                VALUES (
                    ?,
                    JSON_ARRAY(
                        JSON_OBJECT(
                            'type', 'MUST_HAVE',
                            'order', 1,
                            'content', '거위털 충전재'
                        ),
                        JSON_OBJECT(
                            'type', 'AVOID',
                            'order', 1,
                            'content', '큰 로고'
                        )
                    ),
                    JSON_ARRAY()
                )
                """,
                name
        );

        return jdbcTemplate.queryForObject(
                "SELECT id FROM categories WHERE name = ?",
                Long.class,
                name
        );
    }

    private Account signup(String email) throws Exception {
        String request = objectMapper.writeValueAsString(
                Map.of(
                        "email", email,
                        "password", "Example123!"
                )
        );

        JsonNode data = readSuccess(
                mockMvc.perform(
                        post("/api/v1/auth/signup")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(request)
                )
        );

        return new Account(
                data.path("user").path("userId").longValue(),
                data.path("accessToken").asString()
        );
    }

    private ResultActions putCriteria(
            Account account,
            long categoryId,
            UpdateCriteriaRequest request
    ) throws Exception {
        return mockMvc.perform(
                put(PATH + "/{categoryId}", categoryId)
                        .header(
                                HttpHeaders.AUTHORIZATION,
                                "Bearer " + account.token()
                        )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                objectMapper.writeValueAsString(request)
                        )
        );
    }

    private JsonNode save(
            Account account,
            long categoryId,
            UpdateCriteriaRequest request
    ) throws Exception {
        return readSuccess(
                putCriteria(account, categoryId, request)
        );
    }

    private ResultActions getSingle(
            Account account,
            long categoryId
    ) throws Exception {
        return mockMvc.perform(
                get(PATH + "/{categoryId}", categoryId)
                        .header(
                                HttpHeaders.AUTHORIZATION,
                                "Bearer " + account.token()
                        )
        );
    }

    private ResultActions getList(Account account) throws Exception {
        return mockMvc.perform(
                get(PATH).header(
                        HttpHeaders.AUTHORIZATION,
                        "Bearer " + account.token()
                )
        );
    }

    private JsonNode readSuccess(ResultActions actions) throws Exception {
        var result = actions
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.code").value("COMMON200"))
                .andReturn();

        return objectMapper.readTree(
                result.getResponse().getContentAsString()
        ).path("data");
    }

    private void assertError(
            ResultActions actions,
            int expectedStatus,
            String expectedCode
    ) throws Exception {
        actions
                .andExpect(status().is(expectedStatus))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value(expectedCode))
                .andExpect(jsonPath("$.data").value(nullValue()));
    }

    private long criterionId(JsonNode criteria, String content) {
        for (JsonNode item : criteria.path("items")) {
            if (content.equals(item.path("content").asString())) {
                return item.path("criterionId").longValue();
            }
        }

        throw new AssertionError(
                "조건을 찾을 수 없습니다: " + content
        );
    }

    private DatabaseState databaseState() {
        return new DatabaseState(
                jdbcTemplate.queryForList("""
                        SELECT id, user_id, category_id, budget_max,
                               created_at, updated_at
                        FROM criteria_sets
                        ORDER BY id
                        """),
                jdbcTemplate.queryForList("""
                        SELECT id, criteria_set_id, condition_type,
                               content, source, sort_order,
                               created_at, updated_at
                        FROM criteria_items
                        ORDER BY id
                        """)
        );
    }

    private long count(String table) {
        return switch (table) {
            case "criteria_sets" -> jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM criteria_sets",
                    Long.class
            );
            case "criteria_items" -> jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM criteria_items",
                    Long.class
            );
            default -> throw new IllegalArgumentException(
                    "지원하지 않는 테스트 테이블"
            );
        };
    }

    private static UpdateCriteriaRequest body(
            int budgetMax,
            UpdateCriteriaRequest.Item... items
    ) {
        return new UpdateCriteriaRequest(
                budgetMax,
                List.of(items)
        );
    }

    private static UpdateCriteriaRequest.Item custom(
            String content,
            int sortOrder
    ) {
        return item(
                "MUST_HAVE",
                content,
                "CUSTOM",
                sortOrder
        );
    }

    private static UpdateCriteriaRequest.Item item(
            String type,
            String content,
            String source,
            int sortOrder
    ) {
        return new UpdateCriteriaRequest.Item(
                type,
                content,
                source,
                sortOrder
        );
    }

    private record Account(
            long userId,
            String token
    ) {
    }

    private record DatabaseState(
            List<Map<String, Object>> sets,
            List<Map<String, Object>> items
    ) {
    }
}