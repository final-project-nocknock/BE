package com.nocknock.domain.knock.repository;

import com.nocknock.domain.knock.dto.response.KnockListResponse;
import com.nocknock.domain.knock.dto.response.KnockListResponse.KnockSummary;
import com.nocknock.domain.knock.dto.response.KnockListResponse.ProductSummary;
import com.nocknock.domain.knock.service.KnockQueryService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@Testcontainers
class KnockQueryIntegrationTest {

    @Container
    private static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

    private static KnockQueryService service;

    @BeforeAll
    static void prepareKnocks() {
        var dataSource = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        new ResourceDatabasePopulator(new ClassPathResource("db/01_erdcloud_import.sql"),
                new ClassPathResource("db/02_mysql_constraints.sql")).execute(dataSource);
        var jdbc = new JdbcTemplate(dataSource);
        jdbc.update("INSERT INTO users (id) VALUES (7), (8)");
        jdbc.update("INSERT INTO categories (id, name, recommended_chips, classification_keywords) VALUES (1, '숏패딩', '[]', '[]')");
        jdbc.update("INSERT INTO advertisers (id, name) VALUES (1, '오브넬')");
        jdbc.update("""
                INSERT INTO products (id, category_id, advertiser_id, name, price, image_url, summary, features, description)
                VALUES (1, 1, 1, '하프문 후드 다운', 198000, NULL, '', '[]', ''),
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
                       (201, 9,  1, 7, 1, 'WAITING',  '[]', 90, '', 1, NULL, NULL),
                       (202, 9,  1, 7, 4, 'ADMITTED', '[]', 90, '', 3, '2026-12-20 11:01:00', '2026-12-20 11:02:00'),
                       (300, 11, 2, 8, 1, 'WAITING',  '[]', 90, '', 1, NULL, NULL)
                """);
        service = new KnockQueryService(new KnockQueryRepository(new NamedParameterJdbcTemplate(dataSource)));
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
}
