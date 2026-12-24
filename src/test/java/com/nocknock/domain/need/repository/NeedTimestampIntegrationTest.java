package com.nocknock.domain.need.repository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.time.LocalDateTime;
import java.util.TimeZone;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@SuppressWarnings("SqlResolve")
@Testcontainers
@Isolated
class NeedTimestampIntegrationTest {

    @Container
    static final MySQLContainer MYSQL =
            new MySQLContainer("mysql:8.4")
                    .withDatabaseName("nocknock_need_time_test");

    private JdbcTemplate jdbcTemplate;
    private NeedRepository needRepository;

    @BeforeEach
    void prepareDatabase() throws Exception {
        String jdbcUrl = MYSQL.getJdbcUrl();
        String separator = jdbcUrl.contains("?") ? "&" : "?";

        // 드라이버와 DB 연결 세션의 시간대를 UTC로 명시한다.
        var dataSource = new DriverManagerDataSource(
                jdbcUrl
                        + separator
                        + "connectionTimeZone=UTC"
                        + "&forceConnectionTimeZoneToSession=true",
                MYSQL.getUsername(),
                MYSQL.getPassword()
        );

        jdbcTemplate = new JdbcTemplate(dataSource);
        needRepository = new NeedRepository(jdbcTemplate);

        long tableCount = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM information_schema.tables
                WHERE table_schema = DATABASE()
                  AND table_name = 'categories'
                """,
                Long.class
        );

        if (tableCount == 0L) {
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

        // 이 클래스 전용 컨테이너의 데이터만 정리한다.
        jdbcTemplate.update("DELETE FROM needs");
        jdbcTemplate.update("DELETE FROM users");
        jdbcTemplate.update("DELETE FROM categories");

        jdbcTemplate.update("""
                INSERT INTO users (
                    id,
                    user_type,
                    email,
                    password_hash
                )
                VALUES (
                    7,
                    'MEMBER',
                    'time-test@example.com',
                    'test-only-placeholder'
                )
                """);

        jdbcTemplate.update("""
                INSERT INTO categories (
                    id,
                    name,
                    recommended_chips,
                    classification_keywords
                )
                VALUES (
                    11,
                    '숏패딩',
                    JSON_ARRAY(),
                    JSON_ARRAY('숏패딩')
                )
                """);
    }

    @ParameterizedTest(name = "JVM 시간대: {0}")
    @ValueSource(strings = {
            "UTC",
            "Asia/Seoul"
    })
    void preservesUtcDateTimeFieldsRegardlessOfJvmTimeZone(
            String zoneId
    ) {
        TimeZone originalTimeZone = TimeZone.getDefault();

        try {
            TimeZone.setDefault(
                    TimeZone.getTimeZone(zoneId)
            );

            LocalDateTime expected =
                    LocalDateTime.parse(
                            "2026-12-24T12:00:00.123456"
                    );

            long needId = needRepository.createNeed(
                    7L,
                    11L,
                    "숏패딩을 찾아요.",
                    expected
            );

            LocalDateTime createdAt = jdbcTemplate.queryForObject("""
                    SELECT created_at
                    FROM needs
                    WHERE id = ?
                    """,
                    (row, rowNumber) ->
                            row.getObject(
                                    "created_at",
                                    LocalDateTime.class
                            ),
                    needId
            );

            LocalDateTime updatedAt = jdbcTemplate.queryForObject("""
                    SELECT updated_at
                    FROM needs
                    WHERE id = ?
                    """,
                    (row, rowNumber) ->
                            row.getObject(
                                    "updated_at",
                                    LocalDateTime.class
                            ),
                    needId
            );

            assertNotNull(createdAt);
            assertNotNull(updatedAt);

            assertEquals(expected, createdAt);
            assertEquals(expected, updatedAt);

        } finally {
            // 다른 테스트에 영향을 주지 않도록 반드시 복원한다.
            TimeZone.setDefault(originalTimeZone);
        }
    }
}