package com.nocknock.domain.need.service;

import com.nocknock.domain.knock.exception.KnockErrorCode;
import com.nocknock.domain.knock.service.KnockAdmitService;
import com.nocknock.domain.need.exception.NeedErrorCode;
import com.nocknock.domain.review.dto.ReviewCriteriaSnapshot;
import com.nocknock.domain.review.service.ProductReviewService;
import com.nocknock.domain.review.service.ReviewCompletionService;
import com.nocknock.domain.review.service.ReviewInputService.ReviewInput;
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
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(properties = {"spring.sql.init.mode=never", "spring.jpa.hibernate.ddl-auto=validate"})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class NeedQueryCloseIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-24T12:00:00.123456789Z");

    @Container
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

    @DynamicPropertySource
    static void configureDataSource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
    }

    @Autowired JdbcTemplate jdbc;
    @Autowired NeedQueryService query;
    @Autowired NeedCloseService close;
    @Autowired KnockAdmitService admit;
    @Autowired ReviewCompletionService completion;
    @MockitoBean Clock clock;

    @BeforeAll
    static void createSchema() {
        var source = new DriverManagerDataSource(
                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        new ResourceDatabasePopulator(
                new ClassPathResource("db/01_erdcloud_import.sql"),
                new ClassPathResource("db/02_mysql_constraints.sql"),
                new ClassPathResource("db/03_auth_tokens.sql")
        ).execute(source);
    }

    @BeforeEach
    void prepareData() {
        when(clock.instant()).thenReturn(NOW);
        when(clock.getZone()).thenReturn(ZoneOffset.UTC);
        for (String table : List.of("knocks", "reviews", "needs", "products", "advertisers", "users", "categories")) {
            jdbc.update("DELETE FROM " + table);
        }
        jdbc.update("INSERT INTO users (id) VALUES (7), (8)");
        jdbc.update("INSERT INTO categories (id, name, recommended_chips, classification_keywords) VALUES (1, '숏패딩', '[]', '[]')");
        jdbc.update("INSERT INTO advertisers (id, name) VALUES (1, '테스트')");
        for (int id = 1; id <= 4; id++) {
            jdbc.update("""
                    INSERT INTO products (id, category_id, advertiser_id, name, price, summary, features, description)
                    VALUES (?, 1, 1, '상품', 100000, '', '[]', '')
                    """, id);
        }
        jdbc.update("""
                INSERT INTO needs (id, user_id, category_id, content, status)
                VALUES (1, 7, 1, '패딩', 'OPEN'), (2, 8, 1, '다른 사용자', 'OPEN')
                """);
        jdbc.update("""
                INSERT INTO reviews (id, need_id, status, criteria_snapshot, started_at,
                                     completed_at, applicant_count, passed_count, knock_count, rejection_counts)
                VALUES (11, 1, 'COMPLETED', '{"budgetMax":200000,"criteria":[]}',
                        '2026-12-24 10:00:00', '2026-12-24 10:01:00', 5, 4, 3, '{"OVER_BUDGET":1}')
                """);
        jdbc.update("""
                INSERT INTO reviews (id, need_id, status, criteria_snapshot, started_at,
                                     completed_at, applicant_count, passed_count, knock_count, rejection_counts)
                VALUES (12, 1, 'COMPLETED', '{"budgetMax":200000,"criteria":[]}',
                        '2026-12-24 09:00:00', '2026-12-24 09:01:00', 1, 1, 1, '{}')
                """);
        // 최신 심사는 생성 시각으로 선택되므로 순서를 고정한다.
        jdbc.update("UPDATE reviews SET created_at = '2026-12-24 10:00:00' WHERE id = 11");
        jdbc.update("UPDATE reviews SET created_at = '2026-12-24 09:00:00' WHERE id = 12");
        int id = 1;
        for (String status : List.of("WAITING", "OPENED", "ADMITTED", "RETURNED")) {
            jdbc.update("""
                    INSERT INTO knocks (id, review_id, need_id, user_id, product_id, status, checks,
                                        fit_score, recommendation_reason, sort_order, opened_at, decided_at)
                    VALUES (?, ?, 1, 7, ?, ?, '[]', 90, '', ?, '2026-12-24 10:02:00',
                            CASE WHEN ? IN ('ADMITTED', 'RETURNED') THEN '2026-12-24 10:03:00' ELSE NULL END)
                    """, id, id == 4 ? 12 : 11, id, status, id == 4 ? 1 : id, status);
            id++;
        }
    }

    @Test
    void validatesStatusAndOwnership() {
        assertEquals(List.of(1L), query.getOpenNeeds(7, "OPEN").needs().stream()
                .map(need -> need.needId()).toList());
        assertEquals(GlobalErrorCode.BAD_REQUEST,
                assertThrows(CustomException.class, () -> query.getOpenNeeds(7, "CLOSED")).getErrorCode());
        for (long id : List.of(2L, 999L)) {
            assertEquals(NeedErrorCode.NEED_NOT_FOUND,
                    assertThrows(CustomException.class, () -> query.getNeed(7, id)).getErrorCode());
            assertEquals(NeedErrorCode.NEED_NOT_FOUND,
                    assertThrows(CustomException.class, () -> close.updateNeedClosed(7, id)).getErrorCode());
        }
    }

    @Test
    void returnsRejectionCountsEvenWithPassedProducts() {
        var review = query.getNeed(7, 1).latestReview();
        assertTrue(review.hasPassedProducts());
        assertEquals("BUDGET_EXCEEDED", review.rejectionCounts().getFirst().reason());
        assertEquals("20만 원 초과", review.rejectionCounts().getFirst().label());
        assertEquals(1, review.rejectionCounts().getFirst().count());
    }

    @Test
    void hidesResultsWhileProcessingOrFailed() {
        for (String status : List.of("PROCESSING", "FAILED")) {
            jdbc.update("UPDATE reviews SET status = ?, completed_at = ? WHERE id = 11",
                    status, "PROCESSING".equals(status) ? null : "2026-12-24 11:00:00");
            var review = query.getNeed(7, 1).latestReview();
            assertNull(review.hasPassedProducts());
            assertNull(review.knockCount());
            assertNull(review.firstKnockId());
            assertNull(review.rejectionCounts());
        }
    }

    @Test
    void closesIdempotentlyAndPreservesDecisions() {
        var decisions = jdbc.queryForList("SELECT id, decided_at FROM knocks WHERE id IN (3, 4) ORDER BY id");
        var first = close.updateNeedClosed(7, 1);
        var repeated = close.updateNeedClosed(7, 1);
        assertEquals(NOW.truncatedTo(ChronoUnit.MICROS), first.closedAt());
        assertEquals(first.closedAt(), repeated.closedAt());
        assertEquals(2, first.expiredKnockCount());
        assertEquals(0, repeated.expiredKnockCount());
        assertEquals(List.of("EXPIRED", "EXPIRED", "ADMITTED", "RETURNED"),
                jdbc.queryForList("SELECT status FROM knocks ORDER BY id", String.class));
        assertEquals(decisions, jdbc.queryForList("SELECT id, decided_at FROM knocks WHERE id IN (3, 4) ORDER BY id"));
        assertEquals("COMPLETED", query.getNeed(7, 1).latestReview().status());
        assertTrue(query.getOpenNeeds(7, "OPEN").needs().isEmpty());
    }

    @Test
    void settlesLostReviewsIncludingPreviouslyClosedNeeds() {
        jdbc.update("UPDATE reviews SET status = 'PROCESSING', completed_at = NULL WHERE id = 11");
        close.updateNeedClosed(7, 1);
        assertEquals("FAILED", query.getNeed(7, 1).latestReview().status());
        assertNotNull(query.getNeed(7, 1).latestReview().completedAt());
        jdbc.update("UPDATE reviews SET status = 'PROCESSING', completed_at = NULL WHERE id = 11");
        close.updateNeedClosed(7, 1);
        assertEquals("FAILED", query.getNeed(7, 1).latestReview().status());
    }

    @Test
    void preservesStateWhenCloseRacesWithAdmission() throws Exception {
        race(() -> close.updateNeedClosed(7, 1), () -> {
            try {
                admit.admit(7, 2);
            } catch (CustomException exception) {
                assertEquals(KnockErrorCode.KNOCK_CONFLICT, exception.getErrorCode());
            }
        });
        assertEquals("CLOSED", query.getNeed(7, 1).status());
        String status = jdbc.queryForObject("SELECT status FROM knocks WHERE id = 2", String.class);
        assertTrue(Set.of("ADMITTED", "EXPIRED").contains(status));
        assertEquals("ADMITTED".equals(status),
                jdbc.queryForObject("SELECT decided_at IS NOT NULL FROM knocks WHERE id = 2", Boolean.class));
    }

    @Test
    void preservesStateWhenCloseRacesWithCompletion() throws Exception {
        jdbc.update("DELETE FROM knocks");
        jdbc.update("UPDATE reviews SET status = 'PROCESSING', completed_at = NULL WHERE id = 11");
        var input = new ReviewInput(11, 1, 7, 1, "패딩",
                new ReviewCriteriaSnapshot(200000, List.of()), List.of(), Set.of());
        race(() -> close.updateNeedClosed(7, 1), () -> {
            try {
                completion.complete(input, new ProductReviewService.Result(0, List.of(), List.of()));
            } catch (IllegalStateException exception) {
                assertEquals("진행 중인 심사만 완료할 수 있습니다.", exception.getMessage());
            }
        });
        var need = query.getNeed(7, 1);
        assertEquals("CLOSED", need.status());
        assertTrue(Set.of("COMPLETED", "FAILED").contains(need.latestReview().status()));
        assertNotNull(need.latestReview().completedAt());
        assertEquals(0, need.remainingKnockCount());
    }

    private void race(Runnable first, Runnable second) throws Exception {
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var futures = List.of(first, second).stream().map(task -> executor.submit(() -> {
                assertTrue(start.await(10, TimeUnit.SECONDS));
                task.run();
                return null;
            })).toList();
            start.countDown();
            for (var future : futures) {
                future.get(20, TimeUnit.SECONDS);
            }
        }
    }
}