package com.nocknock.domain.knock.service;

import com.nocknock.domain.knock.dto.response.KnockListResponse;
import com.nocknock.domain.knock.repository.KnockQueryRepository;
import com.nocknock.global.exception.CustomException;
import com.nocknock.global.exception.GlobalErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class KnockQueryService {

    private final KnockQueryRepository knockQueryRepository;

    @Transactional(readOnly = true)
    public KnockListResponse getUndecidedKnocks(long userId, Long reviewId) {
        if (reviewId != null && reviewId <= 0) {
            throw new CustomException(GlobalErrorCode.BAD_REQUEST);
        }

        var knocks = knockQueryRepository.findUndecidedKnocks(userId, reviewId);
        return new KnockListResponse(knocks.size(), knocks);
    }
}
