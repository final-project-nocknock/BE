package com.nocknock.domain.knock.service;

import com.nocknock.domain.knock.dto.response.KnockAdmitResponse;
import com.nocknock.domain.knock.exception.KnockErrorCode;
import com.nocknock.domain.knock.repository.KnockRepository;
import com.nocknock.domain.review.repository.ReviewRequestRepository;
import com.nocknock.global.exception.CustomException;
import com.nocknock.global.exception.GlobalErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class KnockAdmitService {

    private final KnockRepository knockRepository;
    private final ReviewRequestRepository reviewRequestRepository;
    private final Clock clock;

    @Transactional
    public KnockAdmitResponse admit(long userId, long knockId) {
        if (knockId <= 0) {
            throw new CustomException(GlobalErrorCode.BAD_REQUEST);
        }

        long needId = knockRepository.findOwnedNeedId(knockId, userId)
                .orElseThrow(() -> new CustomException(KnockErrorCode.KNOCK_NOT_FOUND));
        var need = reviewRequestRepository.findOwnedNeedForUpdate(needId, userId)
                .orElseThrow(() -> new CustomException(KnockErrorCode.KNOCK_NOT_FOUND));
        var knock = knockRepository.findOwnedByIdForUpdate(knockId, userId)
                .orElseThrow(() -> new CustomException(KnockErrorCode.KNOCK_NOT_FOUND));
        if (!"OPEN".equals(need.status())) {
            throw new CustomException(KnockErrorCode.KNOCK_CONFLICT);
        }

        knock.admit(LocalDateTime.now(clock));
        return new KnockAdmitResponse(knock.getId(), knock.getStatus());
    }
}
