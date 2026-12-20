package com.nocknock.domain.knock.repository;

import com.nocknock.domain.knock.dto.response.KnockListResponse;
import com.nocknock.domain.knock.dto.response.KnockListResponse.KnockSummary;
import com.nocknock.domain.knock.dto.response.KnockListResponse.ProductSummary;
import com.nocknock.domain.knock.dto.response.KnockDetailResponse.Check;
import com.nocknock.domain.knock.dto.response.KnockDetailResponse.Feature;
import com.nocknock.domain.knock.entity.Knock;
import com.nocknock.domain.knock.exception.KnockErrorCode;
import com.nocknock.domain.knock.service.KnockDetailService;
import com.nocknock.domain.knock.service.KnockQueryService;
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
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(properties = {
        "spring.sql.init.mode=never",
        "spring.jpa.hibernate.ddl-auto=validate"
})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class KnockQueryIntegrationTest {

    private static final Instant FIRST_OPEN_AT = Instant.parse("2026-12-20T12:15:30.123456Z");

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
    private KnockQueryService service;

    @Autowired
    private KnockDetailService detailService;

    @MockitoBean
    private Clock clock;

    @BeforeEach
    void configureClock() {
        when(clock.getZone()).thenReturn(ZoneOffset.UTC);
        when(clock.instant()).thenReturn(FIRST_OPEN_AT);
    }

    @BeforeAll
    static void prepareKnocks() {
        var dataSource = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        new ResourceDatabasePopulator(new ClassPathResource("db/01_erdcloud_import.sql"),
                new ClassPathResource("db/02_mysql_constraints.sql"),
                new ClassPathResource("db/03_auth_tokens.sql")).execute(dataSource);
        var jdbc = new JdbcTemplate(dataSource);
        jdbc.update("INSERT INTO users (id) VALUES (7), (8)");
        jdbc.update("INSERT INTO categories (id, name, recommended_chips, classification_keywords) VALUES (1, '숏패딩', '[]', '[]')");
        jdbc.update("INSERT INTO advertisers (id, name) VALUES (1, '오브넬')");
        jdbc.update("""
                INSERT INTO products (id, category_id, advertiser_id, name, price, image_url, summary, features, description)
                VALUES (1, 1, 1, '하프문 후드 다운', 198000, NULL, '',
                        '[{"name":"충전재","value":"거위 솜털 80%"}, "색상: 차콜"]', ''),
                       (2, 1, 1, '상품 2', 150000, 'https://example.com/padding.jpg', '', '[]', ''),
                       (3, 1, 1, '상품 3', 160000, NULL, '', '[]', ''),
                       (4, 1, 1, '상품 4', 170000, NULL, '', '[]', ''),
                       (5, 1, 1, '상품 5', 180000, NULL, '', '[]', ''),
                       (6, 1, 1, '상품 6', 190000, NULL, '', '[]', '')
                """);
        jdbc.update("INSERT INTO needs (id, user_id, category_id, content) VALUES (1, 7, 1, '숏패딩'), (2, 8, 1, '숏패딩')");
        jdbc.update("""
                INSERT INTO reviews (id, need_id, status, criteria_snapshot, started_at, completed_at,
                                     created_at, applicant_count, passed_count, knock_count)
                VALUES (10, 1, 'COMPLETED', '{}', '2026-12-20 10:00:00', '2026-12-20 10:00:10', '2026-12-20 10:00:00', 3, 3, 3),
                       (9,  1, 'COMPLETED', '{}', '2026-12-20 11:00:00', '2026-12-20 11:00:10', '2026-12-20 11:00:00', 3, 3, 3),
                       (11, 2, 'COMPLETED', '{}', '2026-12-20 12:00:00', '2026-12-20 12:00:10', '2026-12-20 12:00:00', 1, 1, 1)
                """);
        jdbc.update("""
                INSERT INTO knocks (id, review_id, need_id, user_id, product_id, status, checks,
                                    fit_score, recommendation_reason, sort_order, opened_at, decided_at)
                VALUES (100, 10, 1, 7, 3, 'WAITING',  '[]', 90, '', 1, NULL, NULL),
                       (101, 10, 1, 7, 5, 'RETURNED', '[]', 90, '', 2, '2026-12-20 10:01:00', '2026-12-20 10:02:00'),
                       (102, 10, 1, 7, 6, 'EXPIRED',  '[]', 90, '', 3, NULL, NULL),
                       (200, 9,  1, 7, 2, 'OPENED',   '[]', 90, '', 2, '2026-12-20 11:01:00', NULL),
                       (201, 9,  1, 7, 1, 'WAITING',
                        '[{"conditionType":"BUDGET","content":"21만 원 이하","result":"PASS","evidence":"198,000원"},
                          {"criterionId":7,"conditionType":"MUST_HAVE","content":"발수","result":"UNKNOWN","evidence":null}]',
                        90, '', 1, NULL, NULL),
                       (202, 9,  1, 7, 4, 'ADMITTED', '[]', 90, '', 3, '2026-12-20 11:01:00', '2026-12-20 11:02:00'),
                       (300, 11, 2, 8, 1, 'WAITING',  '[]', 90, '', 1, NULL, NULL)
                """);
    }

    @Test
    void returnsOnlyTheUsersUndecidedKnocksInReviewAndDisplayOrder() {
        var result = service.getUndecidedKnocks(7L, null);

        assertEquals(3, result.totalCount());
        assertEquals(List.of(201L, 200L, 100L), result.knocks().stream().map(KnockSummary::knockId).toList());
        assertEquals(new KnockSummary(201L, 1L, 9L, new ProductSummary("하프문 후드 다운", "오브넬", 198_000, null)),
                result.knocks().getFirst());
        assertEquals("https://example.com/padding.jpg", result.knocks().get(1).product().imageUrl());
    }

    @Test
    void filtersByReviewAndReturnsEmptyForInvisibleOrUnknownReviews() {
        var result = service.getUndecidedKnocks(7L, 9L);

        assertEquals(2, result.totalCount());
        assertEquals(List.of(201L, 200L), result.knocks().stream().map(KnockSummary::knockId).toList());
        assertEquals(new KnockListResponse(0, List.of()), service.getUndecidedKnocks(7L, 11L));
        assertEquals(new KnockListResponse(0, List.of()), service.getUndecidedKnocks(7L, 999L));
    }

    @Test
    void returnsSavedChecksAndRecordsTheFirstOpeningOnly() {
        var result = detailService.getKnock(7L, 201L);

        assertEquals(201L, result.knockId());
        assertEquals(1L, result.needId());
        assertEquals(9L, result.reviewId());
        assertEquals(Knock.Status.OPENED, result.status());
        assertEquals("OPENED", jdbc.queryForObject("SELECT status FROM knocks WHERE id = 201", String.class));
        assertEquals("하프문 후드 다운", result.product().name());
        assertEquals("오브넬", result.product().advertiserName());
        assertEquals(198_000, result.product().price());
        assertEquals("차콜", result.product().color());
        assertNull(result.product().imageUrl());
        assertEquals(List.of(new Feature("충전재", "거위 솜털 80%"), new Feature("색상", "차콜")),
                result.product().features());
        assertEquals(List.of(new Check("BUDGET", "21만 원 이하", "PASS", "198,000원"),
                new Check("MUST_HAVE", "발수", "UNKNOWN", null)), result.checks());
        assertEquals(LocalDateTime.ofInstant(FIRST_OPEN_AT, ZoneOffset.UTC), findOpenedAt(201L));

        when(clock.instant()).thenReturn(FIRST_OPEN_AT.plusSeconds(30));
        assertEquals(Knock.Status.OPENED, detailService.getKnock(7L, 201L).status());
        assertEquals(LocalDateTime.ofInstant(FIRST_OPEN_AT, ZoneOffset.UTC), findOpenedAt(201L));
    }

    @Test
    void keepsAdmittedStatusAndOpeningTimeWhenReadingTheProduct() {
        var result = detailService.getKnock(7L, 202L);

        assertEquals(Knock.Status.ADMITTED, result.status());
        assertEquals("ADMITTED", jdbc.queryForObject("SELECT status FROM knocks WHERE id = 202", String.class));
        assertNull(result.product().color());
        assertEquals(List.of(), result.product().features());
        assertEquals(LocalDateTime.parse("2026-12-20T11:01:00"), findOpenedAt(202L));
    }

    @Test
    void rejectsOtherUsersKnocksAndMissingKnocksWithoutOpeningAnything() {
        var otherUsersKnock = assertThrows(CustomException.class, () -> detailService.getKnock(7L, 300L));
        var missingKnock = assertThrows(CustomException.class, () -> detailService.getKnock(7L, 999L));

        assertEquals(KnockErrorCode.KNOCK_NOT_FOUND, otherUsersKnock.getErrorCode());
        assertEquals(KnockErrorCode.KNOCK_NOT_FOUND, missingKnock.getErrorCode());
        assertEquals("WAITING", jdbc.queryForObject("SELECT status FROM knocks WHERE id = 300", String.class));
        assertNull(findOpenedAt(300L));
    }

    @Test
    void rejectsNonPositiveKnockIds() {
        var error = assertThrows(CustomException.class, () -> detailService.getKnock(7L, 0L));

        assertEquals(GlobalErrorCode.BAD_REQUEST, error.getErrorCode());
    }

    private LocalDateTime findOpenedAt(long knockId) {
        return jdbc.queryForObject("SELECT opened_at FROM knocks WHERE id = ?",
                (row, rowNumber) -> row.getObject("opened_at", LocalDateTime.class), knockId);
    }
}
