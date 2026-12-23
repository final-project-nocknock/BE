package com.nocknock.domain.review.repository;

import com.nocknock.domain.review.dto.ReviewCandidate;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import tools.jackson.databind.json.JsonMapper;

import java.sql.ResultSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ReviewInputRepositoryTest {

    @Test
    void mapsProductFeaturesToReviewEvidenceInStoredOrder() throws Exception {
        var row = mock(ResultSet.class);
        when(row.getLong("id")).thenReturn(3L);
        when(row.getLong("category_id")).thenReturn(7L);
        when(row.getInt("price")).thenReturn(198_000);
        when(row.getString("name")).thenReturn("하프문 후드 다운");
        when(row.getString("features")).thenReturn("""
                [{"name":"충전재","value":"거위 솜털 80%"}, "세탁 방법: 찬물 손세탁"]
                """);
        when(row.getString("description")).thenReturn("로고 없이 깔끔한 후드 숏패딩입니다.");
        var jdbc = mock(JdbcTemplate.class);
        when(jdbc.query(anyString(), ArgumentMatchers.<RowMapper<ReviewCandidate>>any(), eq(5L), eq(7L)))
                .thenAnswer(call -> {
                    RowMapper<ReviewCandidate> mapper = call.getArgument(1);
                    return List.of(mapper.mapRow(row, 0));
                });
        var repository = new ReviewInputRepository(jdbc, JsonMapper.builder().build());

        assertEquals(List.of(new ReviewCandidate(3L, 7L, 198_000, "하프문 후드 다운",
                List.of("충전재: 거위 솜털 80%", "세탁 방법: 찬물 손세탁"),
                "로고 없이 깔끔한 후드 숏패딩입니다."
        )), repository.findProducts(7L, 5L));
    }
}
