package com.nocknock.domain.need.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class NeedRepository {

    private final JdbcTemplate jdbcTemplate;

    public Optional<Long> findOpenNeedId(
            long userId,
            long categoryId
    ) {
        return jdbcTemplate.query("""
                SELECT id
                FROM needs
                WHERE user_id = ?
                  AND category_id = ?
                  AND status = 'OPEN'
                """,
                (row, rowNumber) -> row.getLong("id"),
                userId,
                categoryId
        ).stream().findFirst();
    }

    public long createNeed(
            long userId,
            long categoryId,
            String content,
            LocalDateTime now
    ) {
        var keyHolder = new GeneratedKeyHolder();

        jdbcTemplate.update(connection -> {
            var statement = connection.prepareStatement("""
                    INSERT INTO needs (
                        user_id,
                        category_id,
                        content,
                        status,
                        created_at,
                        updated_at
                    )
                    VALUES (?, ?, ?, 'OPEN', ?, ?)
                    """,
                    Statement.RETURN_GENERATED_KEYS
            );

            statement.setLong(1, userId);
            statement.setLong(2, categoryId);
            statement.setString(3, content);
            statement.setTimestamp(4, Timestamp.valueOf(now));
            statement.setTimestamp(5, Timestamp.valueOf(now));

            return statement;
        }, keyHolder);

        Number key = keyHolder.getKey();

        if (key == null) {
            throw new IllegalStateException(
                    "의뢰 ID를 확인할 수 없습니다."
            );
        }

        return key.longValue();
    }
}