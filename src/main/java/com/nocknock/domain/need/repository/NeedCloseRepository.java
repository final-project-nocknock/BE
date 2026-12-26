package com.nocknock.domain.need.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class NeedCloseRepository {

    private final JdbcTemplate jdbcTemplate;

    public Optional<LockedNeed> findOwnedNeedForUpdate(
            long userId,
            long needId
    ) {
        return jdbcTemplate.query("""
                SELECT status, closed_at
                FROM needs
                WHERE user_id = ?
                  AND id = ?
                FOR UPDATE
                """,
                (row, rowNumber) -> new LockedNeed(
                        row.getString("status"),
                        row.getObject("closed_at", LocalDateTime.class)
                ),
                userId,
                needId
        ).stream().findFirst();
    }

    public void updateNeedClosed(
            long userId,
            long needId,
            LocalDateTime now
    ) {
        int updated = jdbcTemplate.update(connection -> {
            var statement = connection.prepareStatement("""
                    UPDATE needs
                    SET status = 'CLOSED',
                        closed_at = ?,
                        updated_at = ?
                    WHERE user_id = ?
                      AND id = ?
                      AND status = 'OPEN'
                    """);

            statement.setObject(1, now);
            statement.setObject(2, now);
            statement.setLong(3, userId);
            statement.setLong(4, needId);
            return statement;
        });

        if (updated != 1) {
            throw new IllegalStateException(
                    "잠근 의뢰의 종료 상태를 변경하지 못했습니다."
            );
        }
    }

    public int updateUndecidedKnocksExpired(
            long userId,
            long needId,
            LocalDateTime now
    ) {
        return jdbcTemplate.update(connection -> {
            var statement = connection.prepareStatement("""
                    UPDATE knocks
                    SET status = 'EXPIRED',
                        updated_at = ?
                    WHERE user_id = ?
                      AND need_id = ?
                      AND status IN ('WAITING', 'OPENED')
                    """);

            statement.setObject(1, now);
            statement.setLong(2, userId);
            statement.setLong(3, needId);
            return statement;
        });
    }

    public record LockedNeed(
            String status,
            LocalDateTime closedAt
    ) {
    }
}