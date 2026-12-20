package com.nocknock.domain.review.repository;

import com.nocknock.domain.review.dto.ReviewCriteriaSnapshot;
import com.nocknock.domain.review.dto.ReviewCriterion;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class ReviewRequestRepository {

    private final JdbcTemplate jdbcTemplate;

    public Optional<LockedNeed> findOwnedNeedForUpdate(long needId, long userId) {
        return jdbcTemplate.query("""
                SELECT category_id, status
                FROM needs
                WHERE id = ? AND user_id = ?
                FOR UPDATE
                """, (row, rowNumber) ->
                new LockedNeed(row.getLong("category_id"), row.getString("status")),
                needId, userId).stream().findFirst();
    }

    public Optional<ReviewCriteriaSnapshot> findCriteriaSnapshot(long userId, long categoryId) {
        return jdbcTemplate.query("""
                SELECT criteria_sets.budget_max, criteria_items.id AS criterion_id,
                       criteria_items.condition_type, criteria_items.content
                FROM criteria_sets
                LEFT JOIN criteria_items ON criteria_items.criteria_set_id = criteria_sets.id
                WHERE criteria_sets.user_id = ? AND criteria_sets.category_id = ?
                ORDER BY CASE WHEN criteria_items.condition_type = 'MUST_HAVE' THEN 0 ELSE 1 END,
                         criteria_items.sort_order, criteria_items.id
                """, rows -> {
            if (!rows.next()) {
                return Optional.empty();
            }

            int budgetMax = rows.getInt("budget_max");
            List<ReviewCriterion> criteria = new ArrayList<>();
            do {
                Long criterionId = rows.getObject("criterion_id", Long.class);
                if (criterionId != null) {
                    var type = ReviewCriterion.Type.valueOf(rows.getString("condition_type"));
                    criteria.add(new ReviewCriterion(criterionId, type, rows.getString("content")));
                }
            } while (rows.next());
            return Optional.of(new ReviewCriteriaSnapshot(budgetMax, criteria));
        }, userId, categoryId);
    }

    public record LockedNeed(long categoryId, String status) {
    }
}
