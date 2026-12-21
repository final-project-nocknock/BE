package com.nocknock.domain.knock.service;

import com.nocknock.domain.knock.dto.response.KnockListResponse;
import com.nocknock.domain.knock.dto.response.KnockListResponse.KnockSummary;
import com.nocknock.domain.knock.dto.response.KnockListResponse.ProductSummary;
import com.nocknock.domain.knock.repository.KnockQueryRepository;
import com.nocknock.global.exception.CustomException;
import com.nocknock.global.exception.GlobalErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class KnockQueryServiceTest {

    private final KnockQueryRepository repository = mock(KnockQueryRepository.class);
    private final KnockQueryService service = new KnockQueryService(repository);

    @Test
    void returnsTheCountAndSummariesForTheRequestedReview() {
        var knock = new KnockSummary(1L, 2L, 3L, new ProductSummary("하프문 후드 다운", "오브넬", 198_000, null));
        when(repository.findUndecidedKnocks(7L, 3L)).thenReturn(List.of(knock));

        assertEquals(new KnockListResponse(1, List.of(knock)), service.getUndecidedKnocks(7L, 3L));
    }

    @Test
    void returnsAnEmptyListWhenNoKnocksMatch() {
        when(repository.findUndecidedKnocks(7L, null)).thenReturn(List.of());

        assertEquals(new KnockListResponse(0, List.of()), service.getUndecidedKnocks(7L, null));
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1})
    void rejectsNonPositiveReviewIds(long reviewId) {
        var exception = assertThrows(CustomException.class, () -> service.getUndecidedKnocks(7L, reviewId));

        assertEquals(GlobalErrorCode.BAD_REQUEST, exception.getErrorCode());
        verifyNoInteractions(repository);
    }
}
