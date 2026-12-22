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
                ORDER BY r.created_at DESC, r.id DESC, k.sort_order ASC
                """, parameters, (row, rowNumber) -> new KnockSummary(
                row.getLong("knock_id"),
                row.getLong("need_id"),
                row.getLong("review_id"),
                new ProductSummary(
                        row.getString("product_name"), row.getString("advertiser_name"),
                        row.getInt("price"), row.getString("image_url")
                )
        ));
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

    public Optional<Integer> findProductPrice(long productId) {
        return jdbcTemplate.query("SELECT price FROM products WHERE id = :productId",
                Map.of("productId", productId), (row, rowNumber) -> row.getInt("price")).stream().findFirst();
    }

    public record ProductDetails(String name, String advertiserName, int price, String imageUrl, String features) {
    }
}
