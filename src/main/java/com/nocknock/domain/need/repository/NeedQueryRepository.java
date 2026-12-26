package com.nocknock.domain.need.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class NeedQueryRepository {

    private static final String SELECT_NEEDS = """
            SELECT n.id AS need_id,
                   n.category_id,
                   c.name AS category_name,
                   n.content,
                   n.status AS need_status,
                   n.created_at,
                   n.closed_at,
                   r.id AS review_id,
                   r.status AS review_status,
                   r.passed_count,
                   r.knock_count,
                   r.rejection_counts,
                   r.criteria_snapshot,
                   r.started_at,
                   r.completed_at,
                   (
                       SELECT k.id
                       FROM knocks k
                       WHERE k.review_id = r.id
                       ORDER BY k.sort_order ASC, k.id ASC
                       LIMIT 1
                   ) AS first_knock_id,
                   (
                       SELECT COUNT(*)
                       FROM knocks k
                       WHERE k.need_id = n.id
                         AND k.status IN ('WAITING', 'OPENED')
                   ) AS remaining_knock_count
            FROM needs n
            JOIN categories c ON c.id = n.category_id
            LEFT JOIN reviews r ON r.id = (
                SELECT latest.id
                FROM reviews latest
                WHERE latest.need_id = n.id
                ORDER BY latest.created_at DESC, latest.id DESC
                LIMIT 1
            )
            """;

    private final JdbcTemplate jdbcTemplate;

    public List<NeedRow> findOpenNeeds(long userId) {
        return jdbcTemplate.query(
                SELECT_NEEDS + """
                        WHERE n.user_id = ?
                          AND n.status = 'OPEN'
                        ORDER BY n.created_at DESC, n.id DESC
                        """,
                this::mapRow,
                userId
        );
    }

    public Optional<NeedRow> findOwnedNeed(long userId, long needId) {
        return jdbcTemplate.query(
                SELECT_NEEDS + """
                        WHERE n.user_id = ?
                          AND n.id = ?
                        """,
                this::mapRow,
                userId,
                needId
        ).stream().findFirst();
    }

    private NeedRow mapRow(ResultSet row, int rowNumber)
            throws SQLException {
        return new NeedRow(
                row.getLong("need_id"),
                row.getLong("category_id"),
                row.getString("category_name"),
                row.getString("content"),
                row.getString("need_status"),
                instant(row, "created_at"),
                instant(row, "closed_at"),
                row.getObject("review_id", Long.class),
                row.getString("review_status"),
                row.getObject("passed_count", Integer.class),
                row.getObject("knock_count", Integer.class),
                row.getObject("first_knock_id", Long.class),
                row.getString("rejection_counts"),
                row.getString("criteria_snapshot"),
                instant(row, "started_at"),
                instant(row, "completed_at"),
                row.getInt("remaining_knock_count")
        );
    }

    private Instant instant(ResultSet row, String column)
            throws SQLException {
        LocalDateTime value =
                row.getObject(column, LocalDateTime.class);

        return value == null
                ? null
                : value.toInstant(ZoneOffset.UTC);
    }

    public record NeedRow(
            long needId,
            long categoryId,
            String categoryName,
            String content,
            String status,
            Instant createdAt,
            Instant closedAt,
            Long reviewId,
            String reviewStatus,
            Integer passedCount,
            Integer knockCount,
            Long firstKnockId,
            String rejectionCountsJson,
            String criteriaSnapshotJson,
            Instant startedAt,
            Instant completedAt,
            int remainingKnockCount
    ) {
    }
}