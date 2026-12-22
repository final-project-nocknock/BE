package com.nocknock.domain.knock.service;

import com.nocknock.domain.knock.entity.ReturnFeedback;
import com.nocknock.domain.knock.exception.KnockErrorCode;
import com.nocknock.domain.knock.repository.KnockQueryRepository;
import com.nocknock.domain.knock.repository.KnockRepository;
import com.nocknock.domain.knock.repository.ReturnFeedbackRepository;
import com.nocknock.domain.review.repository.ReviewRequestRepository;
import com.nocknock.global.exception.CustomException;
import com.nocknock.global.exception.GlobalErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class KnockReturnService {

    private final KnockRepository knockRepository;
    private final ReviewRequestRepository reviewRequestRepository;
    private final KnockQueryRepository knockQueryRepository;
    private final ReturnFeedbackRepository returnFeedbackRepository;
    private final Clock clock;

    @Transactional
    public void returnKnock(long userId, long knockId, List<String> reasons, List<Long> incorrectCriterionIds,
                            String memo) {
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

        knock.returnToSender(LocalDateTime.now(clock));
        int productPrice = knockQueryRepository.findProductPrice(knock.getProductId())
                .orElseThrow(() -> new CustomException(GlobalErrorCode.INTERNAL_SERVER_ERROR));
        returnFeedbackRepository.save(new ReturnFeedback(knockId, reasons, incorrectCriterionIds, productPrice, memo));
    }
}
