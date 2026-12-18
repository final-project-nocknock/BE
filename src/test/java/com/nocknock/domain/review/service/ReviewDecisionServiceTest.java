package com.nocknock.domain.review.service;

import com.nocknock.domain.review.dto.CriterionCheck;
import com.nocknock.domain.review.dto.ReviewCriterion;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.nocknock.domain.review.dto.CriterionCheck.Result.FAIL;
import static com.nocknock.domain.review.dto.CriterionCheck.Result.PASS;
import static com.nocknock.domain.review.dto.CriterionCheck.Result.UNKNOWN;
import static com.nocknock.domain.review.dto.ReviewCriterion.Type.AVOID;
import static com.nocknock.domain.review.dto.ReviewCriterion.Type.MUST_HAVE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReviewDecisionServiceTest {

    private final ReviewDecisionService service = new ReviewDecisionService();

    @Test
    void rebuildsReasonWhenGeminiAlreadyMarkedOneCriterionUnknown() {
        var filling = new ReviewCriterion(31L, MUST_HAVE, "거위털 충전재");
        var logo = new ReviewCriterion(32L, AVOID, "큰 로고");
        var waterResistance = new ReviewCriterion(33L, MUST_HAVE, "발수");
        var fillingCheck = new CriterionCheck(31L, PASS, "충전재: 거위 솜털 80% · 깃털 20%");
        var logoCheck = new CriterionCheck(32L, PASS, "겉면에 로고가 없어");

        var result = service.decide(
                1L, List.of(fillingCheck.evidence()), "겉면에 로고가 없어 무난하게 어울립니다.",
                List.of(filling, logo, waterResistance),
                List.of(new CriterionCheck(33L, UNKNOWN, "발수"), logoCheck, fillingCheck),
                86, "거위 솜털 충전재를 사용했고 발수 기능이 있습니다."
        );

        assertTrue(result.passed());
        assertEquals(List.of(fillingCheck, logoCheck, new CriterionCheck(33L, UNKNOWN, null)), result.checks());
        assertEquals(86, result.fitScore());
        assertEquals("조건에 맞는 상품 정보는 다음과 같습니다. "
                + fillingCheck.evidence() + " / " + logoCheck.evidence(), result.reason());
    }

    @Test
    void keepsGeminiReasonWhenAllCriteriaPassWithEvidence() {
        var filling = new ReviewCriterion(31L, MUST_HAVE, "거위털 충전재");
        String evidence = "충전재: 거위 솜털 80%";
        var check = new CriterionCheck(31L, PASS, evidence);
        String reason = "거위 솜털이 들어 있어 충전재 조건에 맞습니다.";

        var result = service.decide(1L, List.of(evidence), "", List.of(filling), List.of(check), 86, reason);

        assertTrue(result.passed());
        assertEquals(reason, result.reason());
    }

    @Test
    void rejectsOnAGroundedFailureForEitherCriterionType() {
        var washing = new ReviewCriterion(31L, MUST_HAVE, "물세탁 가능");
        var logo = new ReviewCriterion(32L, AVOID, "큰 로고");

        assertFalse(service.decide(
                3L, List.of("세탁 방법: 드라이클리닝만 가능"), "",
                List.of(washing), List.of(new CriterionCheck(31L, FAIL, "세탁 방법: 드라이클리닝만 가능")),
                90, "거위 솜털을 사용했어요."
        ).passed());
        assertFalse(service.decide(
                6L, List.of("로고: 등판 대형 프린트"), "",
                List.of(logo), List.of(new CriterionCheck(32L, FAIL, "로고: 등판 대형 프린트")),
                90, "물세탁이 가능해요."
        ).passed());
    }

    @Test
    void convertsUnsupportedOrBlankEvidenceToUnknown() {
        var criteria = List.of(
                new ReviewCriterion(31L, MUST_HAVE, "발수"),
                new ReviewCriterion(32L, AVOID, "큰 로고")
        );
        var reportedChecks = List.of(
                new CriterionCheck(31L, PASS, "발수 가공"),
                new CriterionCheck(32L, FAIL, " ")
        );

        var result = service.decide(1L, List.of(), "", criteria, reportedChecks, 70, "확인된 정보가 적어요.");

        assertTrue(result.passed());
        assertEquals(List.of(new CriterionCheck(31L, UNKNOWN, null), new CriterionCheck(32L, UNKNOWN, null)),
                result.checks());
        assertEquals("상품 정보에서 충족을 확인한 조건이 없습니다.", result.reason());
    }

    @Test
    void rebuildsReasonFromPassingEvidenceWhenAVerdictChanges() {
        var criteria = List.of(
                new ReviewCriterion(31L, MUST_HAVE, "거위털 충전재"),
                new ReviewCriterion(32L, MUST_HAVE, "물세탁 가능")
        );
        String fillingEvidence = "충전재: 거위 솜털 80%";
        var checks = List.of(
                new CriterionCheck(31L, PASS, fillingEvidence),
                new CriterionCheck(32L, PASS, "세탁 방법: 찬물 손세탁")
        );

        var result = service.decide(
                1L, List.of(fillingEvidence), "", criteria, checks, 86, "거위털을 사용했고 물세탁이 가능합니다."
        );

        assertEquals(UNKNOWN, result.checks().get(1).result());
        assertEquals("조건에 맞는 상품 정보는 다음과 같습니다. " + fillingEvidence, result.reason());
    }

    @Test
    void usesAnUnconfirmedReasonWhenAllReportedChecksAreAlreadyUnknown() {
        var criteria = List.of(new ReviewCriterion(31L, MUST_HAVE, "물세탁 가능"));
        var checks = List.of(new CriterionCheck(31L, UNKNOWN, null));

        var result = service.decide(1L, List.of(), "", criteria, checks, 70, "물세탁이 가능합니다.");

        assertEquals("상품 정보에서 충족을 확인한 조건이 없습니다.", result.reason());
    }

    @Test
    void rejectsMissingDuplicateAndUnexpectedCriterionIds() {
        var criteria = List.of(new ReviewCriterion(31L, MUST_HAVE, "물세탁 가능"));
        var check = new CriterionCheck(31L, UNKNOWN, null);
        var unexpectedCheck = new CriterionCheck(99L, UNKNOWN, null);

        for (List<CriterionCheck> checks : List.of(List.<CriterionCheck>of(), List.of(check, check),
                List.of(check, unexpectedCheck))) {
            assertThrows(IllegalArgumentException.class,
                    () -> service.decide(1L, List.of(), "", criteria, checks, 70, ""));
        }
    }
}
