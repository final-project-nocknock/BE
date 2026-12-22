package com.nocknock.domain.criteria.repository;

import com.nocknock.domain.criteria.dto.request.UpdateCriteriaRequest;
import com.nocknock.domain.criteria.dto.response.CriteriaResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Repository
@RequiredArgsConstructor
public class CriteriaRepository {

    private final JdbcTemplate jdbcTemplate;

    private static final String SELECT_CRITERIA = """
            SELECT s.id AS set_id, s.category_id, c.name AS category_name,
                   s.budget_max, s.updated_at,
                   i.id AS item_id, i.condition_type,
                   i.content, i.source, i.sort_order
            FROM criteria_sets s
            JOIN categories c ON c.id = s.category_id
            LEFT JOIN criteria_items i ON i.criteria_set_id = s.id
            WHERE s.user_id = ?
            """;

    private static final String ORDER_CRITERIA = """
            ORDER BY s.category_id,
                     CASE WHEN i.condition_type = 'MUST_HAVE' THEN 0 ELSE 1 END,
                     i.sort_order, i.id
            """;

    public List<CriteriaResponse> findAll(long userId) {
        return find(SELECT_CRITERIA + ORDER_CRITERIA, userId);
    }

    public Optional<CriteriaResponse> findByCategory(
            long userId,
            long categoryId
    ) {
        return find(
                SELECT_CRITERIA + " AND s.category_id = ? "
                        + ORDER_CRITERIA,
                userId,
                categoryId
        ).stream().findFirst();
    }

    public Optional<Long> findSetIdForUpdate(
            long userId,
            long categoryId
    ) {
        return jdbcTemplate.query("""
                SELECT id
                FROM criteria_sets
                WHERE user_id = ? AND category_id = ?
                FOR UPDATE
                """,
                (row, rowNumber) -> row.getLong("id"),
                userId,
                categoryId
        ).stream().findFirst();
    }

    public void createSet(
            long userId,
            long categoryId,
            int budgetMax,
            LocalDateTime now
    ) {
        jdbcTemplate.update("""
                INSERT INTO criteria_sets
                    (user_id, category_id, budget_max, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?)
                """,
                userId, categoryId, budgetMax, now, now
        );
    }

    public void updateCriteria(
            long setId,
            int budgetMax,
            List<UpdateCriteriaRequest.Item> requestedItems,
            LocalDateTime now
    ) {
        Map<String, Long> existing = new LinkedHashMap<>();

        jdbcTemplate.query("""
                SELECT id, content
                FROM criteria_items
                WHERE criteria_set_id = ?
                """,
                row -> {
                    existing.put(
                            row.getString("content"),
                            row.getLong("id")
                    );
                },
                setId
        );

        Set<String> requestedContents = requestedItems.stream()
                .map(UpdateCriteriaRequest.Item::content)
                .collect(Collectors.toSet());

        for (var entry : existing.entrySet()) {
            if (!requestedContents.contains(entry.getKey())) {
                jdbcTemplate.update("""
                        DELETE FROM criteria_items
                        WHERE id = ? AND criteria_set_id = ?
                        """,
                        entry.getValue(), setId
                );
            }
        }

        for (var item : requestedItems) {
            Long itemId = existing.get(item.content());

            if (itemId == null) {
                jdbcTemplate.update("""
                        INSERT INTO criteria_items
                            (criteria_set_id, condition_type, content,
                             source, sort_order, created_at, updated_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?)
                        """,
                        setId,
                        item.conditionType(),
                        item.content(),
                        item.source(),
                        item.sortOrder(),
                        now,
                        now
                );
            } else {
                jdbcTemplate.update("""
                        UPDATE criteria_items
                        SET condition_type = ?, source = ?,
                            sort_order = ?, updated_at = ?
                        WHERE id = ? AND criteria_set_id = ?
                        """,
                        item.conditionType(),
                        item.source(),
                        item.sortOrder(),
                        now,
                        itemId,
                        setId
                );
            }
        }

        jdbcTemplate.update("""
                UPDATE criteria_sets
                SET budget_max = ?, updated_at = ?
                WHERE id = ?
                """,
                budgetMax, now, setId
        );
    }

    private List<CriteriaResponse> find(String sql, Object... parameters) {
        return jdbcTemplate.query(sql, rows -> {
            Map<Long, CriteriaResponse> criteria = new LinkedHashMap<>();

            while (rows.next()) {
                long setId = rows.getLong("set_id");
                CriteriaResponse current = criteria.get(setId);

                if (current == null) {
                    Instant updatedAt = rows.getObject(
                            "updated_at", LocalDateTime.class
                    ).toInstant(ZoneOffset.UTC);

                    current = new CriteriaResponse(
                            setId,
                            rows.getLong("category_id"),
                            rows.getString("category_name"),
                            rows.getInt("budget_max"),
                            new ArrayList<>(),
                            updatedAt
                    );
                    criteria.put(setId, current);
                }

                Long itemId = rows.getObject("item_id", Long.class);

                if (itemId != null) {
                    current.items().add(new CriteriaResponse.Item(
                            itemId,
                            rows.getString("condition_type"),
                            rows.getString("content"),
                            rows.getString("source"),
                            rows.getInt("sort_order")
                    ));
                }
            }

            return criteria.values().stream()
                    .map(value -> new CriteriaResponse(
                            value.criteriaSetId(),
                            value.categoryId(),
                            value.categoryName(),
                            value.budgetMax(),
                            List.copyOf(value.items()),
                            value.updatedAt()
                    ))
                    .toList();
        }, parameters);
    }
}