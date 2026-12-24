package com.nocknock.domain.need.controller;

import com.nocknock.domain.need.client.GeminiClassificationClient;
import com.nocknock.domain.need.dto.request.CreateNeedRequest;
import com.nocknock.domain.need.repository.NeedRepository;
import com.nocknock.domain.need.service.NeedService;
import com.nocknock.domain.review.service.ReviewInputService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
        "spring.datasource.hikari.maximum-pool-size=6"
})
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class NeedIntegrationTest {

    @Container
    static final MySQLContainer MYSQL =
            new MySQLContainer("mysql:8.4")
                    .withDatabaseName("nocknock_need_test");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add(
                "spring.datasource.url",
                MYSQL::getJdbcUrl
        );
        registry.add(
                "spring.datasource.username",
                MYSQL::getUsername
        );
        registry.add(
                "spring.datasource.password",
                MYSQL::getPassword
        );
        registry.add(
                "spring.datasource.driver-class-name",
                MYSQL::getDriverClassName
        );
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @MockitoBean
    private GeminiClassificationClient classifier;

    @MockitoBean(name = "reviewExecutor")
    private ThreadPoolTaskExecutor executor;

    @MockitoSpyBean
    private NeedRepository needRepository;

    @MockitoSpyBean
    private NeedService needService;

    @MockitoSpyBean
    private ReviewInputService inputService;

    private Account account;

    @BeforeEach
    void setup() throws Exception {
        // 이 클래스 전용 컨테이너의 데이터만 정리한다.
        for (String table : List.of(
                "knocks",
                "reviews",
                "needs",
                "criteria_items",
                "criteria_sets",
                "auth_tokens",
                "users",
                "categories"
        )) {
            jdbc.update("DELETE FROM " + table);
        }

        // 실제 시드의 고정 ID에 의존하지 않도록 테스트용 품목을 생성한다.
        jdbc.update("""
                INSERT INTO categories (
                    id,
                    name,
                    recommended_chips,
                    classification_keywords
                )
                VALUES
                    (
                        11,
                        '숏패딩',
                        JSON_ARRAY(),
                        JSON_ARRAY('숏패딩', '숏 다운')
                    ),
                    (
                        12,
                        '독서등',
                        JSON_ARRAY(),
                        JSON_ARRAY('독서등', '책상 조명')
                    )
                """);

        account = signup("need@example.com");

        // 기본적으로 외부 판별 실패를 재현하여 키워드 대체를 사용한다.
        when(
                classifier.classify(
                        anyString(),
                        anyList()
                )
        ).thenThrow(
                new IllegalStateException(
                        "테스트용 외부 판별 실패"
                )
        );
    }

    @Test
    void classifiesWithLlmWithoutSavingNeedOrCriteria()
            throws Exception {
        // 기존 예외 설정을 실행하지 않고 정상 응답으로 재설정한다.
        doReturn(Optional.of(12L))
                .when(classifier)
                .classify(
                        anyString(),
                        anyList()
                );

        classify(account, "밤에 책 읽을 조명")
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.data.category.categoryId")
                                .value(12)
                )
                .andExpect(
                        jsonPath("$.data.classificationMethod")
                                .value("LLM")
                )
                .andExpect(
                        jsonPath("$.data.hasCriteria")
                                .value(false)
                );

        // 품목 판별만으로 의뢰나 기준이 저장되면 안 된다.
        assertEquals(0L, count("needs"));
        assertEquals(0L, count("criteria_sets"));
    }

    @Test
    void usesKeywordFallbackAndReturnsExistingNeedForOnlyCurrentUser()
            throws Exception {
        criteria(account, 11);

        long needId = accepted(
                create(account, 11, "숏패딩")
        ).path("needId").longValue();

        // 같은 품목의 키워드가 여러 번 나와도 후보는 하나여야 한다.
        classify(account, "숏패딩과 숏 다운을 찾아요")
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.data.category.categoryId")
                                .value(11)
                )
                .andExpect(
                        jsonPath("$.data.classificationMethod")
                                .value("KEYWORD")
                )
                .andExpect(
                        jsonPath("$.data.hasCriteria")
                                .value(true)
                )
                .andExpect(
                        jsonPath("$.data.existingOpenNeedId")
                                .value(needId)
                );

        Account other = signup("other@example.com");

        // 다른 사용자에게 기준과 열린 의뢰 정보가 노출되면 안 된다.
        classify(other, "숏패딩")
                .andExpect(
                        jsonPath("$.data.hasCriteria")
                                .value(false)
                )
                .andExpect(
                        jsonPath("$.data.existingOpenNeedId")
                                .value(nullValue())
                );
    }

    @Test
    void doesNotChooseArbitrarilyForZeroOrMultipleKeywordMatches()
            throws Exception {
        for (String text : List.of(
                "운동화",
                "숏패딩과 독서등"
        )) {
            classify(account, text)
                    .andExpect(status().isOk())
                    .andExpect(
                            jsonPath("$.data.supported")
                                    .value(false)
                    )
                    .andExpect(
                            jsonPath("$.data.category")
                                    .value(nullValue())
                    );
        }
    }

    @Test
    void preservesNormalUnsupportedLlmResultAndFallsBackForInvalidId()
            throws Exception {
        doReturn(Optional.empty())
                .when(classifier)
                .classify(
                        anyString(),
                        anyList()
                );

        // 외부 판별의 정상적인 미지원 결과는 그대로 유지한다.
        classify(account, "숏패딩")
                .andExpect(
                        jsonPath("$.data.supported")
                                .value(false)
                )
                .andExpect(
                        jsonPath("$.data.classificationMethod")
                                .value("LLM")
                );

        doReturn(Optional.of(999L))
                .when(classifier)
                .classify(
                        anyString(),
                        anyList()
                );

        // 존재하지 않는 품목 ID가 반환되면 키워드 판별로 대체한다.
        classify(account, "숏패딩")
                .andExpect(
                        jsonPath("$.data.category.categoryId")
                                .value(11)
                )
                .andExpect(
                        jsonPath("$.data.classificationMethod")
                                .value("KEYWORD")
                );
    }

    @Test
    void savesNeedReviewAndSnapshotAndExecutesOnlyAfterCommit()
            throws Exception {
        criteria(account, 12);

        JsonNode result = accepted(
                create(
                        account,
                        12,
                        "  숏패딩 말고 조명  "
                )
        );

        // 등록 시에는 문장을 다시 판별하지 않고 사용자가 확인한 품목을 사용한다.
        assertEquals(
                12L,
                result.path("categoryId").longValue()
        );
        assertEquals(
                "숏패딩 말고 조명",
                result.path("content").asString()
        );
        assertEquals(
                "OPEN",
                result.path("status").asString()
        );
        assertEquals(
                "PROCESSING",
                result.path("latestReview")
                        .path("status").asString()
        );

        assertEquals(1L, count("needs"));
        assertEquals(1L, count("reviews"));

        String snapshot = jdbc.queryForObject(
                "SELECT criteria_snapshot FROM reviews",
                String.class
        );

        assertEquals(
                210000,
                mapper.readTree(snapshot)
                        .path("budgetMax").intValue()
        );
        assertEquals(
                "원래 조건",
                mapper.readTree(snapshot)
                        .path("criteria")
                        .get(0)
                        .path("content").asString()
        );

        // 원본 기준을 수정해도 이미 저장된 심사 사본은 유지되어야 한다.
        jdbc.update(
                "UPDATE criteria_items SET content = '수정한 조건'"
        );

        assertEquals(
                snapshot,
                jdbc.queryForObject(
                        "SELECT criteria_snapshot FROM reviews",
                        String.class
                )
        );

        // 아직 보관된 작업을 실행하지 않았으므로 심사 입력 조회도 없어야 한다.
        verifyNoInteractions(
                classifier,
                inputService
        );

        var task = ArgumentCaptor.forClass(
                Runnable.class
        );

        verify(executor).execute(
                task.capture()
        );

        // 요청이 끝나 커밋된 후 보관된 심사 작업을 실행한다.
        task.getValue().run();

        // 상품이 없는 품목은 실패가 아닌 통과 상품 0개의 정상 완료여야 한다.
        assertEquals(
                "COMPLETED",
                jdbc.queryForObject(
                        "SELECT status FROM reviews",
                        String.class
                )
        );
        assertEquals(
                0,
                jdbc.queryForObject(
                        "SELECT knock_count FROM reviews",
                        Integer.class
                ).intValue()
        );
    }

    @Test
    void returnsExistingNeedIdOnDuplicateWithoutAddingReview()
            throws Exception {
        criteria(account, 11);

        long id = accepted(
                create(account, 11, "첫 의뢰")
        ).path("needId").longValue();

        create(account, 11, "두 번째 의뢰")
                .andExpect(status().isConflict())
                .andExpect(
                        jsonPath("$.code")
                                .value("NEED409")
                )
                .andExpect(
                        jsonPath("$.data.existingNeedId")
                                .value(id)
                );

        assertEquals(1L, count("needs"));
        assertEquals(1L, count("reviews"));
    }

    @Test
    void rejectsMissingOrOtherUsersCriteriaAndMissingCategory()
            throws Exception {
        Account other = signup("other@example.com");

        criteria(other, 11);

        // 다른 사용자의 기준을 자신의 의뢰 등록에 사용할 수 없어야 한다.
        error(
                create(account, 11, "숏패딩"),
                409,
                "CRITERIA409"
        );

        error(
                create(account, 999, "숏패딩"),
                404,
                "CATEGORY404"
        );

        assertEquals(0L, count("needs"));
        assertEquals(0L, count("reviews"));

        verifyNoInteractions(executor);
    }

    @Test
    void rejectsInvalidInputAndMissingAuthentication()
            throws Exception {
        error(
                classify(account, " "),
                400,
                "COMMON400"
        );

        error(
                classify(account, "가".repeat(101)),
                400,
                "COMMON400"
        );

        error(
                create(account, 11, "가".repeat(101)),
                400,
                "COMMON400"
        );

        error(
                create(account, 0, "문장"),
                400,
                "COMMON400"
        );

        for (String path : List.of(
                "/api/v1/needs",
                "/api/v1/needs/classify"
        )) {
            error(
                    mockMvc.perform(
                            post(path)
                                    .contentType(
                                            MediaType.APPLICATION_JSON
                                    )
                                    .content("""
                                            {
                                              "categoryId": 11,
                                              "content": "숏패딩"
                                            }
                                            """)
                    ),
                    401,
                    "COMMON401"
            );
        }

        assertEquals(0L, count("needs"));
    }

    @Test
    void rollsBackBothRowsWhenExecutorRejectsInitialReview()
            throws Exception {
        criteria(account, 11);

        doAnswer(invocation -> {
            // 같은 트랜잭션에서 의뢰와 심사가 실제로 저장된 상태인지 확인한다.
            assertEquals(1L, count("needs"));
            assertEquals(1L, count("reviews"));

            throw new RejectedExecutionException(
                    "테스트용 심사 대기열 포화"
            );
        }).when(executor).execute(
                any(Runnable.class)
        );

        error(
                create(account, 11, "숏패딩"),
                503,
                "REVIEW503"
        );

        // 심사 접수가 거절되면 의뢰와 심사가 함께 롤백되어야 한다.
        assertEquals(0L, count("needs"));
        assertEquals(0L, count("reviews"));
    }

    @Test
    void discardsAcceptedTaskWhenOuterTransactionRollsBack() {
        criteria(account, 11);

        new TransactionTemplate(
                transactionManager
        ).executeWithoutResult(status -> {
            needService.createNeed(
                    account.userId(),
                    new CreateNeedRequest(
                            11L,
                            "숏패딩"
                    )
            );

            // 커밋 전에는 실제 심사 입력을 조회하지 않아야 한다.
            verifyNoInteractions(inputService);

            status.setRollbackOnly();
        });

        var task = ArgumentCaptor.forClass(
                Runnable.class
        );

        verify(executor).execute(
                task.capture()
        );

        // 접수된 작업을 실행해도 롤백된 의뢰의 심사는 시작하지 않아야 한다.
        task.getValue().run();

        verifyNoInteractions(inputService);

        assertEquals(0L, count("needs"));
        assertEquals(0L, count("reviews"));
    }

    @Test
    void allowsOnlyOneConcurrentInitialNeedAndReview()
            throws Exception {
        criteria(account, 11);

        var firstLocked = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var secondEntered = new CountDownLatch(1);
        var paused = new AtomicBoolean();
        var role = new ThreadLocal<String>();

        // 두 번째 요청이 실제 서비스 호출에 진입했는지 확인한다.
        doAnswer(invocation -> {
            if ("second".equals(role.get())) {
                secondEntered.countDown();
            }

            return invocation.callRealMethod();

        }).when(needService).createNeed(
                eq(account.userId()),
                any(CreateNeedRequest.class)
        );

        // 사용자 행 잠금 획득 후 첫 번째 요청을 잠시 대기시킨다.
        doAnswer(invocation -> {
            Object result = invocation.callRealMethod();

            if ("first".equals(role.get())
                    && paused.compareAndSet(false, true)) {
                firstLocked.countDown();

                if (!release.await(
                        15,
                        TimeUnit.SECONDS
                )) {
                    throw new IllegalStateException(
                            "첫 요청 대기 시간이 초과됐습니다."
                    );
                }
            }

            return result;

        }).when(needRepository).findOpenNeedId(
                account.userId(),
                11
        );

        var pool = Executors.newFixedThreadPool(2);

        try {
            var first = pool.submit(() -> {
                role.set("first");

                try {
                    return accepted(
                            create(account, 11, "첫 요청")
                    );
                } finally {
                    role.remove();
                }
            });

            assertTrue(
                    firstLocked.await(
                            5,
                            TimeUnit.SECONDS
                    )
            );

            // 별도 연결로 실제 사용자 행 잠금도 확인한다.
            assertUserLocked();

            var second = pool.submit(() -> {
                role.set("second");

                try {
                    return create(
                            account,
                            11,
                            "둘째 요청"
                    );
                } finally {
                    role.remove();
                }
            });

            assertTrue(
                    secondEntered.await(
                            5,
                            TimeUnit.SECONDS
                    )
            );

            // 첫 번째 요청의 잠금이 풀리기 전에는 두 번째 요청이 끝나면 안 된다.
            assertThrows(
                    TimeoutException.class,
                    () -> second.get(
                            300,
                            TimeUnit.MILLISECONDS
                    )
            );

            release.countDown();

            long id = first.get(
                    10,
                    TimeUnit.SECONDS
            ).path("needId").longValue();

            second.get(
                    10,
                    TimeUnit.SECONDS
            ).andExpect(
                    status().isConflict()
            ).andExpect(
                    jsonPath("$.data.existingNeedId")
                            .value(id)
            );

            assertEquals(1L, count("needs"));
            assertEquals(1L, count("reviews"));

            verify(executor, times(1)).execute(
                    any(Runnable.class)
            );

        } finally {
            release.countDown();
            pool.shutdownNow();

            assertTrue(
                    pool.awaitTermination(
                            15,
                            TimeUnit.SECONDS
                    )
            );
        }
    }

    private void assertUserLocked() throws Exception {
        try (var connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);

            try (var statement = connection.prepareStatement("""
                    SELECT id
                    FROM users
                    WHERE id = ?
                    FOR UPDATE NOWAIT
                    """)) {
                statement.setLong(
                        1,
                        account.userId()
                );

                SQLException exception = assertThrows(
                        SQLException.class,
                        () -> {
                            try (var ignored =
                                         statement.executeQuery()) {
                                // 잠금이 없다면 조회가 성공하여 테스트가 실패한다.
                            }
                        }
                );

                assertEquals(
                        3572,
                        exception.getErrorCode()
                );

            } finally {
                connection.rollback();
            }
        }
    }

    private void criteria(
            Account owner,
            long categoryId
    ) {
        jdbc.update("""
                INSERT INTO criteria_sets (
                    user_id,
                    category_id,
                    budget_max
                )
                VALUES (?, ?, 210000)
                """,
                owner.userId(),
                categoryId
        );

        long setId = jdbc.queryForObject("""
                SELECT id
                FROM criteria_sets
                WHERE user_id = ?
                  AND category_id = ?
                """,
                Long.class,
                owner.userId(),
                categoryId
        );

        jdbc.update("""
                INSERT INTO criteria_items (
                    criteria_set_id,
                    condition_type,
                    content,
                    source,
                    sort_order
                )
                VALUES (
                    ?,
                    'MUST_HAVE',
                    '원래 조건',
                    'CUSTOM',
                    1
                )
                """,
                setId
        );
    }

    private Account signup(
            String email
    ) throws Exception {
        var result = mockMvc.perform(
                post("/api/v1/auth/signup")
                        .contentType(
                                MediaType.APPLICATION_JSON
                        )
                        .content(
                                mapper.writeValueAsString(
                                        Map.of(
                                                "email", email,
                                                "password", "Example123!"
                                        )
                                )
                        )
        ).andExpect(
                status().isOk()
        ).andReturn();

        var data = mapper.readTree(
                result.getResponse().getContentAsString()
        ).path("data");

        return new Account(
                data.path("user")
                        .path("userId").longValue(),
                data.path("accessToken").asString()
        );
    }

    private ResultActions classify(
            Account owner,
            String content
    ) throws Exception {
        return mockMvc.perform(
                post("/api/v1/needs/classify")
                        .header(
                                HttpHeaders.AUTHORIZATION,
                                "Bearer " + owner.token()
                        )
                        .contentType(
                                MediaType.APPLICATION_JSON
                        )
                        .content(
                                mapper.writeValueAsString(
                                        Map.of("content", content)
                                )
                        )
        );
    }

    private ResultActions create(
            Account owner,
            long categoryId,
            String content
    ) throws Exception {
        return mockMvc.perform(
                post("/api/v1/needs")
                        .header(
                                HttpHeaders.AUTHORIZATION,
                                "Bearer " + owner.token()
                        )
                        .contentType(
                                MediaType.APPLICATION_JSON
                        )
                        .content(
                                mapper.writeValueAsString(
                                        new CreateNeedRequest(
                                                categoryId,
                                                content
                                        )
                                )
                        )
        );
    }

    private JsonNode accepted(
            ResultActions actions
    ) throws Exception {
        var result = actions
                .andExpect(status().isAccepted())
                .andExpect(
                        jsonPath("$.code")
                                .value("COMMON202")
                )
                .andReturn();

        return mapper.readTree(
                result.getResponse().getContentAsString()
        ).path("data");
    }

    private void error(
            ResultActions actions,
            int expectedStatus,
            String code
    ) throws Exception {
        actions
                .andExpect(
                        status().is(expectedStatus)
                )
                .andExpect(
                        jsonPath("$.code").value(code)
                )
                .andExpect(
                        jsonPath("$.data").value(nullValue())
                );
    }

    private long count(String table) {
        // 호출부는 테스트 내부의 고정된 테이블 이름만 사용한다.
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM " + table,
                Long.class
        );
    }

    private record Account(
            long userId,
            String token
    ) {
    }
}