package com.nocknock.domain.knock.service;

import com.nocknock.domain.knock.dto.response.KnockReturnResponse;
import com.nocknock.domain.knock.dto.response.KnockReturnResponse.BudgetSuggestion;
import com.nocknock.domain.knock.entity.Knock;
import com.nocknock.domain.knock.exception.KnockErrorCode;
import com.nocknock.domain.review.client.GeminiReviewClient;
import com.nocknock.domain.review.dto.CriterionCheck;
import com.nocknock.domain.review.dto.ReviewCandidate;
import com.nocknock.domain.review.dto.ReviewCriteriaSnapshot;
import com.nocknock.domain.review.dto.ReviewCriterion;
import com.nocknock.domain.review.entity.Review;
import com.nocknock.domain.review.exception.InvalidReviewResponseException;
import com.nocknock.domain.review.repository.ReviewInputRepository;
import com.nocknock.domain.review.repository.ReviewRepository;
import com.nocknock.domain.review.service.ProductReviewService;
import com.nocknock.domain.review.service.ReviewCompletionService;
import com.nocknock.domain.review.service.ReviewInputService;
import com.nocknock.global.exception.CustomException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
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
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(properties = {
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:db/01_erdcloud_import.sql,"
                + "classpath:db/02_mysql_constraints.sql,classpath:db/03_auth_tokens.sql",
        "spring.jpa.hibernate.ddl-auto=validate"
})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class KnockReturnIntegrationTest {

    private static final long USER_ID = 7L;
    private static final long KNOCK_ID = 101L;
    private static final Instant NOW = Instant.parse("2026-12-22T03:15:30.123456Z");

    @Container
    private static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4")
            .withCommand("--skip-log-bin");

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
    private KnockReturnService service;

    @Autowired
    private ReviewInputRepository reviewInputRepository;

    @Autowired
    private ReviewRepository reviewRepository;

    @Autowired
    private ReviewInputService reviewInputService;

    @Autowired
    private ProductReviewService productReviewService;

    @Autowired
    private ReviewCompletionService reviewCompletionService;

    @MockitoBean
    private GeminiReviewClient geminiClient;

    @MockitoBean
    private Clock clock;

    @BeforeEach
    void prepareOpenedKnock() {
        when(clock.getZone()).thenReturn(ZoneOffset.UTC);
        when(clock.instant()).thenReturn(NOW);

        jdbc.update("DELETE FROM rules");
        jdbc.update("DELETE FROM return_feedbacks");
        jdbc.update("DELETE FROM knocks");
        jdbc.update("DELETE FROM reviews");
        jdbc.update("DELETE FROM needs");
        jdbc.update("DELETE FROM criteria_sets");
        jdbc.update("DELETE FROM products");
        jdbc.update("DELETE FROM advertisers");
        jdbc.update("DELETE FROM categories");
        jdbc.update("DELETE FROM users");

        jdbc.update("INSERT INTO users (id) VALUES (7), (8)");
        jdbc.update("INSERT INTO categories (id, name, recommended_chips, classification_keywords)"
                + " VALUES (1, 'Coats', '[]', '[]')");
        jdbc.update("INSERT INTO advertisers (id, name) VALUES (1, 'Test advertiser')");
        jdbc.update("""
                INSERT INTO products (id, category_id, advertiser_id, name, price, summary, features, description)
                VALUES (1, 1, 1, 'Coat', 198000, '', '[]', '')
                """);
        jdbc.update("INSERT INTO needs (id, user_id, category_id, content, status) VALUES (1, 7, 1, 'Coat', 'OPEN')");
        jdbc.update("""
                INSERT INTO reviews (id, need_id, status, criteria_snapshot, started_at, completed_at,
                                     applicant_count, passed_count, knock_count)
                VALUES (11, 1, 'COMPLETED', '{}', '2026-12-22 03:00:00', '2026-12-22 03:00:10', 1, 1, 1)
                """);
        jdbc.update("""
                INSERT INTO knocks (id, review_id, need_id, user_id, product_id, status, checks,
                                    fit_score, recommendation_reason, sort_order, opened_at)
                VALUES (101, 11, 1, 7, 1, 'OPENED', '[]', 90, '', 1, '2026-12-22 03:01:00')
                """);
    }

    @Test
    void savesTheOriginalRankingWhenOnlyTheSecondPreferenceBatchFails() {
        service.returnKnock(USER_ID, KNOCK_ID, List.of("OTHER"), List.of(), "Prefer short coats");
        for (int productId = 2; productId <= 22; productId++) {
            jdbc.update("""
                    INSERT INTO products (id, category_id, advertiser_id, name, price, summary, features, description)
                    VALUES (?, 1, 1, 'Coat', 120000, '', '[]', '')
                    """, productId);
        }
        var snapshot = new ReviewCriteriaSnapshot(210_000, List.of());
        var review = reviewRepository.save(new Review(1L, snapshot, LocalDateTime.ofInstant(NOW, ZoneOffset.UTC)));
        when(geminiClient.assess(eq("Coat"), eq(List.of()), anyList(), any())).thenAnswer(call ->
                call.<List<ReviewCandidate>>getArgument(2).stream().map(product ->
                        new GeminiReviewClient.Assessment(product.productId(), List.of(),
                                product.productId() == 2L ? 90 : product.productId() == 22L ? 80 : 70, null))
                        .toList());
        when(geminiClient.score(eq("Coat"), anyList(), anyList(), any()))
                .thenAnswer(call -> call.<List<ReviewCandidate>>getArgument(1).stream().map(product ->
                        new GeminiReviewClient.Assessment(product.productId(), List.of(), 10, null)).toList())
                .thenThrow(new InvalidReviewResponseException("Second batch has invalid scores"));

        var input = reviewInputService.load(review.getId());
        var result = productReviewService.review(input.needContent(), input.categoryId(), snapshot.budgetMax(),
                snapshot.criteria(), input.products(), input.previouslyDeliveredProductIds(), input.preferences());
        reviewCompletionService.complete(input, result);

        verify(geminiClient, times(3)).score(eq("Coat"), anyList(), anyList(), any());
        assertEquals("COMPLETED", jdbc.queryForObject("SELECT status FROM reviews WHERE id = ?", String.class, review.getId()));
        assertEquals(List.of(2L, 22L, 3L), jdbc.queryForList("""
                SELECT product_id FROM knocks WHERE review_id = ? ORDER BY sort_order
                """, Long.class, review.getId()));
        assertEquals(List.of(90, 80, 70), jdbc.queryForList("""
                SELECT fit_score FROM knocks WHERE review_id = ? ORDER BY sort_order
                """, Integer.class, review.getId()));
    }

    @Test
    void savesTheOriginalScoreAndDecisionsWhenPreferenceScoringFails() {
        service.returnKnock(USER_ID, KNOCK_ID, List.of("OTHER"), List.of(), "Prefer short coats");
        jdbc.update("""
                INSERT INTO products (id, category_id, advertiser_id, name, price, summary, features, description)
                VALUES (2, 1, 1, 'Cotton coat', 120000, '', '["Material: Cotton"]', ''),
                       (3, 1, 1, 'Wool coat', 130000, '', '["Material: Wool"]', '')
                """);
        var criterion = new ReviewCriterion(31L, ReviewCriterion.Type.MUST_HAVE, "Cotton");
        var snapshot = new ReviewCriteriaSnapshot(210_000, List.of(criterion));
        var review = reviewRepository.save(new Review(1L, snapshot, LocalDateTime.ofInstant(NOW, ZoneOffset.UTC)));
        when(geminiClient.assess(eq("Coat"), eq(List.of(criterion)), anyList(), any())).thenReturn(List.of(
                new GeminiReviewClient.Assessment(2L, List.of(
                        new CriterionCheck(31L, CriterionCheck.Result.PASS, "Material: Cotton")), 85, "Material: Cotton"),
                new GeminiReviewClient.Assessment(3L, List.of(
                        new CriterionCheck(31L, CriterionCheck.Result.FAIL, "Material: Wool")), 95, "Material: Wool")
        ));
        when(geminiClient.score(eq("Coat"), anyList(), anyList(), any()))
                .thenThrow(new InvalidReviewResponseException("Invalid preference score"));
        var input = reviewInputService.load(review.getId());
        var result = productReviewService.review(input.needContent(), input.categoryId(), snapshot.budgetMax(),
                snapshot.criteria(), input.products(), input.previouslyDeliveredProductIds(), input.preferences());
        reviewCompletionService.complete(input, result);

        verify(geminiClient, times(2)).score(eq("Coat"), anyList(), anyList(), any());
        assertEquals("COMPLETED", jdbc.queryForObject("SELECT status FROM reviews WHERE id = ?", String.class, review.getId()));
        assertEquals(1, jdbc.queryForObject("SELECT passed_count FROM reviews WHERE id = ?", Integer.class, review.getId()));
        assertEquals(List.of(2L), jdbc.queryForList("SELECT product_id FROM knocks WHERE review_id = ?",
                Long.class, review.getId()));
        assertEquals(85, jdbc.queryForObject("SELECT fit_score FROM knocks WHERE review_id = ?", Integer.class, review.getId()));
        assertEquals("Material: Cotton", jdbc.queryForObject("""
                SELECT checks->>'$[1].evidence' FROM knocks WHERE review_id = ?
                """, String.class, review.getId()));
    }

    @Test
    void returnsAnOwnedOpenedKnockAndStoresFeedbackOnlyOnce() {
        jdbc.update("UPDATE products SET price = 189000 WHERE id = 1");
        service.returnKnock(USER_ID, KNOCK_ID, List.of("PRICE_TOO_HIGH"), List.of(15L), "Test memo");

        when(clock.instant()).thenReturn(NOW.plusSeconds(30));
        assertEquals(KnockErrorCode.KNOCK_CONFLICT,
                assertThrows(CustomException.class, () -> returnKnock(USER_ID)).getErrorCode());

        assertEquals("RETURNED", status());
        assertEquals(LocalDateTime.ofInstant(NOW, ZoneOffset.UTC), decidedAt());
        assertEquals(1, feedbackCount());
        assertEquals(0, ruleCount());
        jdbc.queryForObject("""
                SELECT reasons, incorrect_criterion_ids, returned_price, memo
                FROM return_feedbacks WHERE knock_id = ?
                """, (row, rowNumber) -> {
            assertEquals("[\"PRICE_TOO_HIGH\"]", row.getString("reasons"));
            assertEquals("[15]", row.getString("incorrect_criterion_ids"));
            assertEquals(189000, row.getInt("returned_price"));
            assertEquals("Test memo", row.getString("memo"));
            return row.getInt("returned_price");
        }, KNOCK_ID);
    }

    @ParameterizedTest
    @CsvSource({"198000, 190000", "190000, 180000", "10001, 10000"})
    void suggestsTheStrictlyLowerTenThousandWonBudgetWithoutChangingCriteria(int price, int suggestedBudget) {
        jdbc.update("UPDATE products SET price = ? WHERE id = 1", price);
        jdbc.update("INSERT INTO criteria_sets (user_id, category_id, budget_max) VALUES (7, 1, 210000)");

        var response = service.returnKnock(USER_ID, KNOCK_ID,
                List.of("PRICE_TOO_HIGH", "DESIGN_MISMATCH"), List.of(), null);

        assertEquals(new KnockReturnResponse(KNOCK_ID, 1, 1, Knock.Status.RETURNED,
                new BudgetSuggestion("Coats", price, suggestedBudget), null), response);
        assertEquals(210000, jdbc.queryForObject(
                "SELECT budget_max FROM criteria_sets WHERE user_id = 7 AND category_id = 1", Integer.class));
    }

    @Test
    void returnsNoBudgetSuggestionWhenThereIsNoPositiveTenThousandWonAmountBelowThePrice() {
        jdbc.update("UPDATE products SET price = 10000 WHERE id = 1");

        assertNull(returnKnock(USER_ID).budgetSuggestion());
        assertEquals("RETURNED", status());
        assertEquals(1, feedbackCount());
    }

    @Test
    void returnsTheFirstUndecidedKnockInTheSameNeedInListOrderEvenWithAnotherReason() {
        jdbc.update("INSERT INTO categories (id, name, recommended_chips, classification_keywords)"
                + " VALUES (2, 'Bags', '[]', '[]')");
        jdbc.update("INSERT INTO needs (id, user_id, category_id, content, status) VALUES (2, 7, 2, 'Bag', 'OPEN')");
        jdbc.update("""
                INSERT INTO products (id, category_id, advertiser_id, name, price, summary, features, description)
                VALUES (2, 2, 1, 'Bag', 120000, '', '[]', ''),
                       (3, 1, 1, 'Coat 3', 120000, '', '[]', ''),
                       (4, 1, 1, 'Coat 4', 120000, '', '[]', ''),
                       (5, 1, 1, 'Coat 5', 120000, '', '[]', ''),
                       (6, 1, 1, 'Coat 6', 120000, '', '[]', '')
                """);
        jdbc.update("""
                INSERT INTO reviews (id, need_id, status, criteria_snapshot, started_at, created_at, completed_at,
                                     applicant_count, passed_count, knock_count)
                VALUES (12, 1, 'COMPLETED', '{}', '2026-12-22 03:02:00', '2026-12-22 03:02:00',
                        '2026-12-22 03:02:10', 3, 3, 3),
                       (13, 2, 'COMPLETED', '{}', '2026-12-22 03:03:00', '2026-12-22 03:03:00',
                        '2026-12-22 03:03:10', 1, 1, 1)
                """);
        jdbc.update("""
                UPDATE reviews SET created_at = '2026-12-22 03:00:00',
                                   applicant_count = 2, passed_count = 2, knock_count = 2 WHERE id = 11
                """);
        jdbc.update("""
                INSERT INTO knocks (id, review_id, need_id, user_id, product_id, status, checks,
                                    fit_score, recommendation_reason, sort_order, opened_at, decided_at)
                VALUES (102, 13, 2, 7, 2, 'WAITING', '[]', 90, '', 1, NULL, NULL),
                       (103, 12, 1, 7, 3, 'ADMITTED', '[]', 90, '', 1, '2026-12-22 03:03:00', '2026-12-22 03:04:00'),
                       (105, 12, 1, 7, 4, 'OPENED', '[]', 90, '', 2, '2026-12-22 03:03:00', NULL),
                       (104, 12, 1, 7, 5, 'WAITING', '[]', 90, '', 3, NULL, NULL),
                       (106, 11, 1, 7, 6, 'WAITING', '[]', 90, '', 2, NULL, NULL)
                """);

        var response = service.returnKnock(USER_ID, KNOCK_ID, List.of("DESIGN_MISMATCH"), List.of(), null);

        assertEquals(new KnockReturnResponse(KNOCK_ID, 1, 1, Knock.Status.RETURNED, null, 105L), response);
    }

    @Test
    void returnsNullsWhenSkippingFeedbackAndNoOtherKnockRemains() {
        var response = service.returnKnock(USER_ID, KNOCK_ID, List.of(), List.of(), null);

        assertEquals(new KnockReturnResponse(KNOCK_ID, 1, 1, Knock.Status.RETURNED, null, null), response);
        assertEquals(1, feedbackCount());
    }

    @Test
    void rejectsAnotherUsersKnock() {
        assertEquals(KnockErrorCode.KNOCK_NOT_FOUND,
                assertThrows(CustomException.class, () -> returnKnock(8L)).getErrorCode());
        assertUnchanged("OPENED");
    }

    @Test
    void rejectsAnUnopenedKnock() {
        jdbc.update("UPDATE knocks SET status = 'WAITING', opened_at = NULL WHERE id = ?", KNOCK_ID);
        assertEquals(KnockErrorCode.KNOCK_CONFLICT,
                assertThrows(CustomException.class, () -> returnKnock(USER_ID)).getErrorCode());
        assertUnchanged("WAITING");
    }

    @Test
    void rejectsAKnockUnderAClosedNeed() {
        jdbc.update("UPDATE needs SET status = 'CLOSED', closed_at = '2026-12-22 03:10:00' WHERE id = 1");
        assertEquals(KnockErrorCode.KNOCK_CONFLICT,
                assertThrows(CustomException.class, () -> returnKnock(USER_ID)).getErrorCode());
        assertUnchanged("OPENED");
    }

    @Test
    void savesRulesWithTheExpectedScopesAndPayloads() {
        service.returnKnock(USER_ID, KNOCK_ID,
                List.of("UNWANTED_BRAND", "DESIGN_MISMATCH", "SIMILAR_OWNED", "OTHER", "CONDITION_MISMATCH"),
                List.of(), "Test memo");

        assertEquals("RETURNED", status());
        assertEquals(1, feedbackCount());
        assertEquals(List.of("AVOID_DESIGN:1:1", "BLOCK_ADVERTISER:all:1", "MEMO:1:Test memo", "SIMILAR_OWNED:1:1"),
                jdbc.queryForList("""
                        SELECT CONCAT(rule_type, ':', COALESCE(category_id, 'all'), ':',
                               COALESCE(payload->>'$.productId', payload->>'$.advertiserId', payload->>'$.memo'))
                        FROM rules WHERE user_id = 7 AND source_knock_id = 101 ORDER BY rule_type
                        """, String.class));
        assertEquals(List.of("AVOID_DESIGN", "SIMILAR_OWNED", "MEMO"),
                reviewInputRepository.findPreferences(USER_ID, 1L).stream()
                        .map(preference -> preference.type().name()).toList());
        assertEquals("Test memo", reviewInputRepository.findPreferences(USER_ID, 1L).getLast().memo());
        assertTrue(reviewInputRepository.findPreferences(8L, 1L).isEmpty());
        assertTrue(reviewInputRepository.findPreferences(USER_ID, 2L).isEmpty());
    }

    @Test
    void createsOnlyOneActiveBrandBlockForConcurrentReturnsFromDifferentNeeds() throws Exception {
        jdbc.update("INSERT INTO categories (id, name, recommended_chips, classification_keywords)"
                + " VALUES (2, 'Bags', '[]', '[]')");
        jdbc.update("INSERT INTO needs (id, user_id, category_id, content, status) VALUES (2, 7, 2, 'Bag', 'OPEN')");
        jdbc.update("""
                INSERT INTO products (id, category_id, advertiser_id, name, price, summary, features, description)
                VALUES (2, 2, 1, 'Bag', 120000, '', '[]', '')
                """);
        jdbc.update("""
                INSERT INTO reviews (id, need_id, status, criteria_snapshot, started_at, completed_at,
                                     applicant_count, passed_count, knock_count)
                VALUES (12, 2, 'COMPLETED', '{}', '2026-12-22 03:00:00', '2026-12-22 03:00:10', 1, 1, 1)
                """);
        jdbc.update("""
                INSERT INTO knocks (id, review_id, need_id, user_id, product_id, status, checks,
                                    fit_score, recommendation_reason, sort_order, opened_at)
                VALUES (102, 12, 2, 7, 2, 'OPENED', '[]', 90, '', 1, '2026-12-22 03:01:00')
                """);
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var requests = List.of(101L, 102L).stream().map(knockId -> executor.submit(() -> {
                start.await();
                return service.returnKnock(USER_ID, knockId, List.of("UNWANTED_BRAND"), List.of(), null);
            })).toList();
            start.countDown();
            for (var request : requests) {
                assertEquals(Knock.Status.RETURNED, request.get(15, TimeUnit.SECONDS).status());
            }
        }
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM return_feedbacks", Integer.class));
        assertEquals(1, ruleCount());
    }

    @Test
    void rollsBackTheDecisionAndFeedbackWhenSavingARuleFails() {
        jdbc.execute("""
                CREATE TRIGGER reject_rule_insert BEFORE INSERT ON rules FOR EACH ROW
                SIGNAL SQLSTATE '23000' SET MESSAGE_TEXT = 'Test rule insert failure'
                """);
        try {
            assertThrows(DataIntegrityViolationException.class,
                    () -> service.returnKnock(USER_ID, KNOCK_ID, List.of("DESIGN_MISMATCH"), List.of(), null));
            assertUnchanged("OPENED");
            assertEquals(0, ruleCount());
        } finally {
            jdbc.execute("DROP TRIGGER reject_rule_insert");
        }
    }

    @Test
    void readsActiveAdvertiserBlocksAcrossCategoriesForTheOwnerOnly() {
        service.returnKnock(USER_ID, KNOCK_ID, List.of("UNWANTED_BRAND"), List.of(), null);
        jdbc.update("INSERT INTO categories (id, name, recommended_chips, classification_keywords)"
                + " VALUES (2, 'Bags', '[]', '[]')");
        jdbc.update("""
                INSERT INTO products (id, category_id, advertiser_id, name, price, summary, features, description)
                VALUES (2, 2, 1, 'Bag', 120000, '', '[]', '')
                """);

        assertTrue(reviewInputRepository.findProducts(1L, USER_ID).getFirst().blockedAdvertiser());
        assertTrue(reviewInputRepository.findProducts(2L, USER_ID).getFirst().blockedAdvertiser());
        assertFalse(reviewInputRepository.findProducts(2L, 8L).getFirst().blockedAdvertiser());

        jdbc.update("UPDATE rules SET deleted_at = '2026-12-22 04:00:00'");
        assertFalse(reviewInputRepository.findProducts(2L, USER_ID).getFirst().blockedAdvertiser());
    }

    @Test
    void rollsBackFeedbackWhenSavingTheKnockDecisionFails() {
        jdbc.execute("""
                CREATE TRIGGER reject_knock_update BEFORE UPDATE ON knocks FOR EACH ROW
                SIGNAL SQLSTATE '23000' SET MESSAGE_TEXT = 'Test knock update failure'
                """);
        try {
            assertThrows(DataIntegrityViolationException.class,
                    () -> service.returnKnock(USER_ID, KNOCK_ID, List.of("DESIGN_MISMATCH"), List.of(), null));
            assertUnchanged("OPENED");
            assertEquals(0, ruleCount());
        } finally {
            jdbc.execute("DROP TRIGGER reject_knock_update");
        }
    }

    private KnockReturnResponse returnKnock(long userId) {
        return service.returnKnock(userId, KNOCK_ID, List.of("PRICE_TOO_HIGH"), List.of(), null);
    }

    private void assertUnchanged(String expectedStatus) {
        assertEquals(expectedStatus, status());
        assertNull(decidedAt());
        assertEquals(0, feedbackCount());
    }

    private String status() {
        return jdbc.queryForObject("SELECT status FROM knocks WHERE id = ?", String.class, KNOCK_ID);
    }

    private LocalDateTime decidedAt() {
        return jdbc.queryForObject("SELECT decided_at FROM knocks WHERE id = ?",
                (row, rowNumber) -> row.getObject("decided_at", LocalDateTime.class), KNOCK_ID);
    }

    private int feedbackCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM return_feedbacks WHERE knock_id = ?", Integer.class, KNOCK_ID);
    }

    private int ruleCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM rules", Integer.class);
    }
}
