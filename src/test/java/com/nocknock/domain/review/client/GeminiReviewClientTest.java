package com.nocknock.domain.review.client;

import com.nocknock.domain.review.dto.CriterionCheck;
import com.nocknock.domain.review.exception.InvalidReviewResponseException;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GeminiReviewClientTest {

    private final JsonMapper mapper = JsonMapper.builder().build();
    private final GeminiReviewClient client = new GeminiReviewClient(mapper, "", GeminiReviewClient.DEFAULT_MODEL);

    @Test
    void parsesStructuredReviewResults() {
        var assessment = client.parseResponse(response("""
                {"results":[{"productId":1,"checks":[
                  {"criterionId":31,"result":"PASS","evidence":"세탁 방법: 찬물 손세탁"},
                  {"criterionId":32,"result":"UNKNOWN","evidence":null}
                ],"fitScore":86,"reason":"찬물 손세탁이 가능합니다."}]}
                """)).getFirst();

        assertEquals(1L, assessment.productId());
        assertEquals(86, assessment.fitScore());
        assertEquals(List.of(
                new CriterionCheck(31L, CriterionCheck.Result.PASS, "세탁 방법: 찬물 손세탁"),
                new CriterionCheck(32L, CriterionCheck.Result.UNKNOWN, null)
        ), assessment.checks());
    }

    @Test
    void rejectsInvalidJsonAndMissingRequiredFields() {
        for (String text : List.of("{}", " ", "{", """
                {"results":[{"productId":1,"checks":[],"reason":"근거가 부족합니다."}]}
                """)) {
            assertThrows(InvalidReviewResponseException.class, () -> client.parseResponse(response(text)));
        }
    }

    private String response(String text) {
        return mapper.writeValueAsString(Map.of("candidates", List.of(Map.of(
                "finishReason", "STOP", "content", Map.of("parts", List.of(Map.of("text", text)))
        ))));
    }
}
