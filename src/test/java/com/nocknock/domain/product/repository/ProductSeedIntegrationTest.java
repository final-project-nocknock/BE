package com.nocknock.domain.product.repository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import java.sql.Connection;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SuppressWarnings("SqlResolve")
@Testcontainers
class ProductSeedIntegrationTest {

    private static final long SHORT_PADDING_ID = 41L;

    @Container
    static final MySQLContainer MYSQL =
            new MySQLContainer("mysql:8.4")
                    .withDatabaseName("nocknock_product_seed_test")
                    .withCommand("--log-bin-trust-function-creators=1");
    private DriverManagerDataSource dataSource;
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void prepareDatabase() throws Exception {
        dataSource = new DriverManagerDataSource(
                MYSQL.getJdbcUrl(),
                MYSQL.getUsername(),
                MYSQL.getPassword()
        );

        jdbcTemplate = new JdbcTemplate(dataSource);

        // 같은 클래스의 각 테스트에서 기본 스키마를 재사용한다.
        long categoryTableCount = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM information_schema.tables
                WHERE table_schema = DATABASE()
                  AND table_name = 'categories'
                """,
                Long.class
        );

        if (categoryTableCount == 0L) {
            try (var connection = dataSource.getConnection()) {
                ScriptUtils.executeSqlScript(
                        connection,
                        new ClassPathResource(
                                "db/01_erdcloud_import.sql"
                        )
                );

                ScriptUtils.executeSqlScript(
                        connection,
                        new ClassPathResource(
                                "db/02_mysql_constraints.sql"
                        )
                );
            }
        }

        // 이 클래스 전용 MySQL 컨테이너의 데이터만 정리한다.
        jdbcTemplate.execute(
                "DROP TRIGGER IF EXISTS fail_product_seed_test"
        );
        jdbcTemplate.execute(
                "DROP PROCEDURE IF EXISTS seed_nocknock_products_v1"
        );

        jdbcTemplate.update("DELETE FROM products");
        jdbcTemplate.update("DELETE FROM advertisers");
        jdbcTemplate.update("DELETE FROM criteria_items");
        jdbcTemplate.update("DELETE FROM criteria_sets");
        jdbcTemplate.update("DELETE FROM users");
        jdbcTemplate.update("DELETE FROM categories");

        // 품목 ID가 1이 아니어도 시드가 실제 ID를 찾는지 검증한다.
        jdbcTemplate.update("""
                INSERT INTO categories (
                    id,
                    name,
                    recommended_chips,
                    classification_keywords
                )
                VALUES
                    (?, '숏패딩', JSON_ARRAY(), JSON_ARRAY()),
                    (42, '롱패딩', JSON_ARRAY(), JSON_ARRAY()),
                    (43, '통학 백팩', JSON_ARRAY(), JSON_ARRAY()),
                    (44, '독서등', JSON_ARRAY(), JSON_ARRAY())
                """,
                SHORT_PADDING_ID
        );
    }

    @Test
    void seedsSixAdvertisersAndTwelveProductsUsingActualCategoryId()
            throws Exception {
        executeSeed();

        assertEquals(6L, count("advertisers"));
        assertEquals(12L, count("products"));

        assertEquals(
                12L,
                jdbcTemplate.queryForObject("""
                        SELECT COUNT(*)
                        FROM products
                        WHERE category_id = ?
                        """,
                        Long.class,
                        SHORT_PADDING_ID
                ).longValue()
        );

        List<Map<String, Object>> advertiserProductCounts =
                jdbcTemplate.queryForList("""
                        SELECT advertiser_id, COUNT(*) AS product_count
                        FROM products
                        GROUP BY advertiser_id
                        ORDER BY advertiser_id
                        """);

        assertEquals(6, advertiserProductCounts.size());

        for (var row : advertiserProductCounts) {
            assertEquals(
                    2L,
                    ((Number) row.get("product_count")).longValue()
            );
        }

        assertEquals(
                0L,
                jdbcTemplate.queryForObject("""
                        SELECT COUNT(*)
                        FROM products
                        WHERE category_id IN (42, 43, 44)
                        """,
                        Long.class
                ).longValue()
        );

        assertEquals(
                12L,
                jdbcTemplate.queryForObject("""
                        SELECT COUNT(*)
                        FROM products
                        WHERE image_url IS NULL
                          AND JSON_LENGTH(features) = 8
                          AND CHAR_LENGTH(summary) > 0
                          AND CHAR_LENGTH(description) > 0
                          AND CHAR_LENGTH(ad_copy) > 0
                        """,
                        Long.class
                ).longValue()
        );

        assertEquals(
                198000,
                jdbcTemplate.queryForObject(
                        "SELECT price FROM products WHERE id = 1",
                        Integer.class
                ).intValue()
        );

        assertEquals(
                319000,
                jdbcTemplate.queryForObject(
                        "SELECT price FROM products WHERE id = 12",
                        Integer.class
                ).intValue()
        );

        // 모든 상품의 특징 8개가 JSON 문자열인지 확인한다.
        for (long productId = 1; productId <= 12; productId++) {
            for (int featureIndex = 0; featureIndex < 8; featureIndex++) {
                String jsonPath = "$[" + featureIndex + "]";

                String type = jdbcTemplate.queryForObject("""
                        SELECT JSON_TYPE(JSON_EXTRACT(features, ?))
                        FROM products
                        WHERE id = ?
                        """,
                        String.class,
                        jsonPath,
                        productId
                );

                assertEquals("STRING", type);
            }
        }
    }

    @Test
    void preservesMissingWaterRepellencyEvidenceForFirstProduct()
            throws Exception {
        executeSeed();

        String evidence = jdbcTemplate.queryForObject("""
                SELECT CONCAT(
                    CAST(features AS CHAR),
                    ' ',
                    description
                )
                FROM products
                WHERE id = 1
                """,
                String.class
        );

        assertNotNull(evidence);
        assertFalse(evidence.contains("발수"));
        assertFalse(evidence.contains("방수"));
    }

    @Test
    void rerunningIdenticalSeedDoesNotChangeRowsOrTimestamps()
            throws Exception {
        executeSeed();

        DatabaseState before = databaseState();

        executeSeed();

        assertEquals(before, databaseState());
    }

    @Test
    void restoresMissingSeedRowsWithoutChangingExistingRows()
            throws Exception {
        executeSeed();

        var retainedProduct = jdbcTemplate.queryForList(
                "SELECT * FROM products WHERE id = 1"
        );

        jdbcTemplate.update(
                "DELETE FROM products WHERE advertiser_id = 6"
        );
        jdbcTemplate.update(
                "DELETE FROM advertisers WHERE id = 6"
        );

        executeSeed();

        assertEquals(6L, count("advertisers"));
        assertEquals(12L, count("products"));

        assertEquals(
                retainedProduct,
                jdbcTemplate.queryForList(
                        "SELECT * FROM products WHERE id = 1"
                )
        );
    }

    @Test
    void rejectsProductContentConflictWithoutOverwritingData()
            throws Exception {
        executeSeed();

        jdbcTemplate.update(
                "UPDATE products SET price = 1000 WHERE id = 1"
        );

        DatabaseState before = databaseState();

        Exception exception = assertThrows(
                Exception.class,
                this::executeSeed
        );

        assertTrue(
                rootMessage(exception).contains("Product seed conflict")
        );
        assertEquals(before, databaseState());
    }

    @Test
    void rejectsAdvertiserIdConflictWithoutOverwritingData() {
        jdbcTemplate.update("""
                INSERT INTO advertisers (id, name)
                VALUES (1, '기존 광고주')
                """);

        DatabaseState before = databaseState();

        Exception exception = assertThrows(
                Exception.class,
                this::executeSeed
        );

        assertTrue(
                rootMessage(exception).contains("Advertiser seed conflict")
        );
        assertEquals(before, databaseState());
    }

    @Test
    void rejectsMissingCategoryBeforeInsertingBusinessData() {
        jdbcTemplate.update(
                "DELETE FROM categories WHERE id = ?",
                SHORT_PADDING_ID
        );

        Exception exception = assertThrows(
                Exception.class,
                this::executeSeed
        );

        assertTrue(
                rootMessage(exception).contains(
                        "Exactly one short-padding category is required"
                )
        );

        assertEquals(0L, count("advertisers"));
        assertEquals(0L, count("products"));
    }

    @Test
    void rollsBackAdvertisersAndProductsWhenInsertionFailsMidway() {
        // 광고주 INSERT 이후 상품 INSERT 중간에 실제 DB 오류를 발생시킨다.
        jdbcTemplate.execute("""
                CREATE TRIGGER fail_product_seed_test
                BEFORE INSERT ON products
                FOR EACH ROW
                BEGIN
                    IF NEW.id = 6 THEN
                        SIGNAL SQLSTATE '45000'
                            SET MESSAGE_TEXT = 'forced product insertion failure';
                    END IF;
                END
                """);

        Exception exception = assertThrows(
                Exception.class,
                this::executeSeed
        );

        assertTrue(
                rootMessage(exception).contains(
                        "forced product insertion failure"
                )
        );

        // 상품 적재가 실패하면 먼저 넣었던 광고주도 롤백되어야 한다.
        assertEquals(0L, count("advertisers"));
        assertEquals(0L, count("products"));

        // 기존 품목 데이터는 유지되어야 한다.
        assertEquals(4L, count("categories"));
    }

    @Test
    void preservesExistingUserAndCriteriaData() throws Exception {
        // 인증에 사용하지 않는 테스트 전용 데이터다.
        jdbcTemplate.update("""
                INSERT INTO users (
                    id,
                    user_type,
                    email,
                    password_hash
                )
                VALUES (
                    100,
                    'MEMBER',
                    'seed-test@example.com',
                    'test-only-placeholder'
                )
                """);

        jdbcTemplate.update("""
                INSERT INTO criteria_sets (
                    id,
                    user_id,
                    category_id,
                    budget_max
                )
                VALUES (100, 100, ?, 210000)
                """,
                SHORT_PADDING_ID
        );

        var usersBefore = jdbcTemplate.queryForList(
                "SELECT * FROM users ORDER BY id"
        );

        var criteriaBefore = jdbcTemplate.queryForList(
                "SELECT * FROM criteria_sets ORDER BY id"
        );

        executeSeed();

        assertEquals(
                usersBefore,
                jdbcTemplate.queryForList(
                        "SELECT * FROM users ORDER BY id"
                )
        );

        assertEquals(
                criteriaBefore,
                jdbcTemplate.queryForList(
                        "SELECT * FROM criteria_sets ORDER BY id"
                )
        );
    }

    @Test
    void rollsBackWhenSeedCountVerificationFails() {
        // 상품 6번을 106번으로 저장하게 만들어,
        // 원본 시드의 최종 개수 검증에서 불일치가 발생하도록 한다.
        jdbcTemplate.execute("""
            CREATE TRIGGER fail_product_seed_test
            BEFORE INSERT ON products
            FOR EACH ROW
            SET NEW.id = IF(NEW.id = 6, 106, NEW.id)
            """);

        DatabaseState before = databaseState();

        Exception exception = assertThrows(
                Exception.class,
                this::executeSeed
        );

        assertTrue(
                rootMessage(exception).contains(
                        "Product seed count verification failed"
                )
        );

        assertEquals(before, databaseState());
        assertEquals(0L, count("advertisers"));
        assertEquals(0L, count("products"));
        assertEquals(4L, count("categories"));
    }

    private void executeSeed() throws Exception {
        try (var connection = dataSource.getConnection()) {
            // 같은 물리 연결에서 조회한다.
            // suppressClose=true이므로 JdbcTemplate이 연결을 닫지 않는다.
            var sessionDataSource = new SingleConnectionDataSource(
                    connection,
                    true
            );
            var sessionJdbcTemplate = new JdbcTemplate(sessionDataSource);

            DatabaseState before = databaseState(sessionJdbcTemplate);

            try {
                executeSeed(connection);
            } catch (RuntimeException exception) {
                // 연결을 닫기 전에 확인해야 시드의 ROLLBACK을 검증할 수 있다.
                assertEquals(
                        before,
                        databaseState(sessionJdbcTemplate),
                        "오류 발생 시 연결 종료 전에 기존 데이터로 롤백되어야 합니다."
                );

                assertSeedLockReleased();

                throw exception;
            }

            // 성공한 경우에도 연결을 닫기 전에 잠금 해제를 검증한다.
            assertSeedLockReleased();
        }
    }

    private void executeSeed(Connection connection) throws Exception {
        var resource = new ClassPathResource(
                "db/05_products_advertisers_seed.sql"
        );

        String sql;

        try (var input = resource.getInputStream()) {
            sql = new String(
                    input.readAllBytes(),
                    StandardCharsets.UTF_8
            );
        }

        // DELIMITER는 MySQL CLI 명령이므로 제거한다.
        // ScriptUtils에는 구분자 $$를 직접 지정한다.
        sql = sql.replaceAll(
                "(?im)^[\\t ]*DELIMITER[^\\r\\n]*",
                ""
        );

        var encodedResource = new EncodedResource(
                new ByteArrayResource(
                        sql.getBytes(StandardCharsets.UTF_8)
                ),
                StandardCharsets.UTF_8
        );

        // 이 메서드에서는 전달받은 연결을 닫지 않는다.
        ScriptUtils.executeSqlScript(
                connection,
                encodedResource,
                false,
                false,
                "--",
                "$$",
                "/*",
                "*/"
        );
    }

    private void assertSeedLockReleased() {
        // DriverManagerDataSource는 별도의 연결을 생성한다.
        // 시드 실행 연결이 아직 열린 상태에서 잠금 소유자가 없는지 확인한다.
        Long ownerConnectionId = jdbcTemplate.queryForObject(
                "SELECT IS_USED_LOCK('nocknock_product_seed_v1')",
                Long.class
        );

        assertNull(
                ownerConnectionId,
                "시드 실행 연결을 닫기 전에 명명된 잠금이 해제되어야 합니다."
        );
    }

    private DatabaseState databaseState() {
        return databaseState(jdbcTemplate);
    }

    private DatabaseState databaseState(JdbcTemplate template) {
        return new DatabaseState(
                template.queryForList(
                        "SELECT * FROM advertisers ORDER BY id"
                ),
                template.queryForList(
                        "SELECT * FROM products ORDER BY id"
                )
        );
    }

    private long count(String table) {
        return switch (table) {
            case "advertisers" -> jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM advertisers",
                    Long.class
            );
            case "products" -> jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM products",
                    Long.class
            );
            case "categories" -> jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM categories",
                    Long.class
            );
            default -> throw new IllegalArgumentException(
                    "지원하지 않는 테스트 테이블"
            );
        };
    }

    private String rootMessage(Throwable exception) {
        Throwable root = exception;

        while (root.getCause() != null) {
            root = root.getCause();
        }

        return String.valueOf(root.getMessage());
    }

    private record DatabaseState(
            List<Map<String, Object>> advertisers,
            List<Map<String, Object>> products
    ) {
    }
}