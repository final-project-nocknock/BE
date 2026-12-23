package com.nocknock.domain.knock.repository;

import com.nocknock.domain.knock.dto.response.KnockListResponse.KnockSummary;
import com.nocknock.domain.knock.dto.response.KnockListResponse.ProductSummary;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Types;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class KnockQueryRepository {

    private static final String UNDECIDED_ORDER = "ORDER BY r.created_at DESC, r.id DESC, k.sort_order ASC";

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public List<KnockSummary> findUndecidedKnocks(long userId, Long reviewId) {
        var parameters = new MapSqlParameterSource("userId", userId)
                .addValue("reviewId", reviewId, Types.BIGINT);
        return jdbcTemplate.query("""
                SELECT k.id AS knock_id, k.need_id, k.review_id,
                       p.name AS product_name, a.name AS advertiser_name, p.price, p.image_url
                FROM knocks k
                JOIN reviews r ON r.id = k.review_id
                JOIN products p ON p.id = k.product_id
                JOIN advertisers a ON a.id = p.advertiser_id
                WHERE k.user_id = :userId
                  AND k.status IN ('WAITING', 'OPENED')
                  AND (:reviewId IS NULL OR k.review_id = :reviewId)
                """ + UNDECIDED_ORDER, parameters, (row, rowNumber) -> new KnockSummary(
                row.getLong("knock_id"),
                row.getLong("need_id"),
                row.getLong("review_id"),
                new ProductSummary(
                        row.getString("product_name"), row.getString("advertiser_name"),
                        row.getInt("price"), row.getString("image_url")
                )
        ));
    }

    public Optional<Long> findNextUndecidedKnockId(long userId, long needId, long returnedKnockId) {
        return jdbcTemplate.query("""
                SELECT k.id
                FROM knocks k
                JOIN reviews r ON r.id = k.review_id
                WHERE k.user_id = :userId AND k.need_id = :needId
                  AND k.id <> :returnedKnockId
                  AND k.status IN ('WAITING', 'OPENED')
                """ + UNDECIDED_ORDER + " LIMIT 1",
                Map.of("userId", userId, "needId", needId, "returnedKnockId", returnedKnockId),
                (row, rowNumber) -> row.getLong("id")).stream().findFirst();
    }

    public Optional<ProductDetails> findProductDetails(long productId) {
        return jdbcTemplate.query("""
                SELECT p.name AS product_name, a.name AS advertiser_name, p.price, p.image_url, p.features
                FROM products p
                JOIN advertisers a ON a.id = p.advertiser_id
                WHERE p.id = :productId
                """, Map.of("productId", productId), (row, rowNumber) -> new ProductDetails(
                row.getString("product_name"), row.getString("advertiser_name"),
                row.getInt("price"), row.getString("image_url"), row.getString("features")
        )).stream().findFirst();
    }

    public Optional<ReturnProduct> findReturnProduct(long productId) {
        return jdbcTemplate.query("SELECT price, advertiser_id FROM products WHERE id = :productId",
                Map.of("productId", productId),
                (row, rowNumber) -> new ReturnProduct(row.getInt("price"), row.getLong("advertiser_id")))
                .stream().findFirst();
    }

    public record ReturnProduct(int price, long advertiserId) {
    }

    public record ProductDetails(String name, String advertiserName, int price, String imageUrl, String features) {
    }
}
