package com.nocknock.domain.need.service;

import com.nocknock.domain.need.dto.response.NeedCloseResponse;
import com.nocknock.domain.need.exception.NeedErrorCode;
import com.nocknock.domain.need.repository.NeedCloseRepository;
import com.nocknock.global.exception.CustomException;
import com.nocknock.global.exception.GlobalErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Service
@RequiredArgsConstructor
public class NeedCloseService {

    private final NeedCloseRepository needCloseRepository;
    private final Clock clock;

    @Transactional
    public NeedCloseResponse updateNeedClosed(
            long userId,
            long needId
    ) {
        if (needId <= 0) {
            throw new CustomException(GlobalErrorCode.BAD_REQUEST);
        }

        var need = needCloseRepository
                .findOwnedNeedForUpdate(userId, needId)
                .orElseThrow(() ->
                        new CustomException(NeedErrorCode.NEED_NOT_FOUND)
                );

        if ("CLOSED".equals(need.status())) {
            if (need.closedAt() == null) {
                throw new IllegalStateException(
                        "종료된 의뢰의 종료 시각이 없습니다."
                );
            }

            return new NeedCloseResponse(
                    needId,
                    "CLOSED",
                    need.closedAt().toInstant(ZoneOffset.UTC),
                    0
            );
        }

        if (!"OPEN".equals(need.status())) {
            throw new IllegalStateException(
                    "처리할 수 없는 의뢰 상태입니다."
            );
        }

        LocalDateTime now =
                LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);

        needCloseRepository.updateNeedClosed(
                userId,
                needId,
                now
        );

        int expiredCount =
                needCloseRepository.updateUndecidedKnocksExpired(
                        userId,
                        needId,
                        now
                );

        return new NeedCloseResponse(
                needId,
                "CLOSED",
                now.toInstant(ZoneOffset.UTC),
                expiredCount
        );
    }
}