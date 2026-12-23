package com.nocknock.domain.knock.service;

import com.nocknock.domain.knock.dto.response.KnockAdmitResponse;
import com.nocknock.domain.knock.entity.Knock;
import com.nocknock.domain.knock.exception.KnockErrorCode;
import com.nocknock.domain.review.repository.ReviewRequestRepository;
import com.nocknock.global.exception.CustomException;
import com.nocknock.global.exception.GlobalErrorCode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(properties = {"spring.sql.init.mode=never", "spring.jpa.hibernate.ddl-auto=validate"})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class KnockAdmitIntegrationTest {

    private static final long USER_ID = 7L;
    private static final Instant DECIDED_AT = Instant.parse("2026-12-21T03:15:30.123456Z");

    @Container
    private static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

    @DynamicPropertySource
    static void configureDataSource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("spring.datasource.driver-class-name", MYSQL::getDriverClassName);
    }

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private KnockAdmitService service;

    @MockitoBean
    private Clock clock;

    @MockitoSpyBean
    private ReviewRequestRepository reviewRequestRepository;

    @BeforeAll
    static void prepareData() {
        var dataSource = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        new ResourceDatabasePopulator(new ClassPathResource("db/01_erdcloud_import.sql"),
                new ClassPathResource("db/02_mysql_constraints.sql"),
                new ClassPathResource("db/03_auth_tokens.sql")).execute(dataSource);
        var jdbc = new JdbcTemplate(dataSource);
        jdbc.update("INSERT INTO users (id) VALUES (7), (8)");
        jdbc.update("INSERT INTO categories (id, name, recommended_chips, classification_keywords) VALUES (1, '숏패딩', '[]', '[]')");
        jdbc.update("INSERT INTO advertisers (id, name) VALUES (1, '오브넬')");
        jdbc.update("""
                INSERT INTO products (id, category_id, advertiser_id, name, price, summary, features, description)
                VALUES (1, 1, 1, '하프문 후드 다운', 198000, '', '[]', ''),
                       (2, 1, 1, '상품 2', 150000, '', '[]', ''),
                       (3, 1, 1, '상품 3', 160000, '', '[]', ''),
                       (4, 1, 1, '상품 4', 170000, '', '[]', '')
                """);
        jdbc.update("""
                INSERT INTO needs (id, user_id, category_id, content, status, closed_at)
                VALUES (1, 7, 1, '숏패딩을 찾아요.', 'OPEN', NULL),
                       (2, 7, 1, '숏패딩을 찾아요.', 'CLOSED', '2026-12-20 10:03:00')
                """);
        jdbc.update("""
                INSERT INTO reviews (id, need_id, status, criteria_snapshot, started_at, completed_at,
                                     applicant_count, passed_count, knock_count)
                VALUES (11, 1, 'COMPLETED', '{}', '2026-12-20 10:00:00', '2026-12-20 10:00:10', 3, 3, 3),
                       (12, 2, 'COMPLETED', '{}', '2026-12-20 10:00:00', '2026-12-20 10:00:10', 1, 1, 1)
                """);
        jdbc.update("""
                INSERT INTO knocks (id, review_id, need_id, user_id, product_id, status, checks,
                                    fit_score, recommendation_reason, sort_order, opened_at)
                VALUES (101, 11, 1, 7, 1, 'OPENED', '[]', 90, '', 1, '2026-12-20 10:01:00'),
                       (102, 11, 1, 7, 2, 'OPENED', '[]', 90, '', 2, '2026-12-20 10:01:00'),
                       (103, 11, 1, 7, 3, 'WAITING', '[]', 90, '', 3, NULL),
                       (104, 12, 2, 7, 4, 'OPENED', '[]', 90, '', 1, '2026-12-20 10:01:00')
                """);
    }

    @BeforeEach
    void configureClock() {
        when(clock.getZone()).thenReturn(ZoneOffset.UTC);
        when(clock.instant()).thenReturn(DECIDED_AT);
    }

    @Test
    void admitsAnOpenedKnockAndStoresItsDecisionTimeInUtc() {
        assertEquals(new KnockAdmitResponse(101L, Knock.Status.ADMITTED), service.admit(USER_ID, 101L));
        assertEquals("ADMITTED", findStatus(101L));
        assertEquals(LocalDateTime.ofInstant(DECIDED_AT, ZoneOffset.UTC), findDecidedAt(101L));
    }

    @Test
    void rejectsWaitingKnocksAndKnocksUnderClosedNeeds() {
        assertEquals(KnockErrorCode.KNOCK_CONFLICT,
                assertThrows(CustomException.class, () -> service.admit(USER_ID, 103L)).getErrorCode());
        assertEquals(KnockErrorCode.KNOCK_CONFLICT,
                assertThrows(CustomException.class, () -> service.admit(USER_ID, 104L)).getErrorCode());
        assertEquals("WAITING", findStatus(103L));
        assertEquals("OPENED", findStatus(104L));
        assertNull(findDecidedAt(103L));
        assertNull(findDecidedAt(104L));
    }

    @Test
    void rejectsInvalidMissingAndOtherUsersKnockIds() {
        assertEquals(GlobalErrorCode.BAD_REQUEST,
                assertThrows(CustomException.class, () -> service.admit(USER_ID, 0L)).getErrorCode());
        assertEquals(KnockErrorCode.KNOCK_NOT_FOUND,
                assertThrows(CustomException.class, () -> service.admit(USER_ID, 999L)).getErrorCode());
        assertEquals(KnockErrorCode.KNOCK_NOT_FOUND,
                assertThrows(CustomException.class, () -> service.admit(8L, 103L)).getErrorCode());
        assertEquals("WAITING", findStatus(103L));
    }

    @Test
    void admitsOnlyOnceWhenRequestsOverlapAndPreservesTheDecisionTime() throws Exception {
        var firstHoldsLocks = new CountDownLatch(1);
        var secondAttemptsNeedLock = new CountDownLatch(1);
        var releaseFirst = new CountDownLatch(1);
        var firstClockCall = new AtomicBoolean(true);
        var needLockAttempts = new AtomicInteger();

        doAnswer(invocation -> {
            if (needLockAttempts.incrementAndGet() == 2) {
                secondAttemptsNeedLock.countDown();
            }
            return invocation.callRealMethod();
        }).when(reviewRequestRepository).findOwnedNeedForUpdate(1L, USER_ID);
        doAnswer(invocation -> {
            if (firstClockCall.getAndSet(false)) {
                firstHoldsLocks.countDown();
                if (!releaseFirst.await(10, TimeUnit.SECONDS)) {
                    throw new AssertionError("첫 번째 요청의 잠금을 해제하지 못했습니다.");
                }
                return DECIDED_AT;
            }
            return DECIDED_AT.plusSeconds(30);
        }).when(clock).instant();

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> service.admit(USER_ID, 102L));
            try {
                assertTrue(firstHoldsLocks.await(10, TimeUnit.SECONDS));
                var second = executor.submit(() -> service.admit(USER_ID, 102L));
                assertTrue(secondAttemptsNeedLock.await(10, TimeUnit.SECONDS));
                releaseFirst.countDown();

                assertEquals(new KnockAdmitResponse(102L, Knock.Status.ADMITTED), first.get(10, TimeUnit.SECONDS));
                var failure = assertThrows(ExecutionException.class, () -> second.get(10, TimeUnit.SECONDS));
                var conflict = assertInstanceOf(CustomException.class, failure.getCause());
                assertEquals(KnockErrorCode.KNOCK_CONFLICT, conflict.getErrorCode());
                assertEquals("ADMITTED", findStatus(102L));
                assertEquals(LocalDateTime.ofInstant(DECIDED_AT, ZoneOffset.UTC), findDecidedAt(102L));
            } finally {
                releaseFirst.countDown();
            }
        }
    }

    private String findStatus(long knockId) {
        return jdbc.queryForObject("SELECT status FROM knocks WHERE id = ?", String.class, knockId);
    }

    private LocalDateTime findDecidedAt(long knockId) {
        return jdbc.queryForObject("SELECT decided_at FROM knocks WHERE id = ?",
                (row, rowNumber) -> row.getObject("decided_at", LocalDateTime.class), knockId);
    }
}
