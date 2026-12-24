package com.nocknock.domain.need.service;

import com.nocknock.domain.category.exception.CategoryErrorCode;
import com.nocknock.domain.category.repository.CategoryRepository;
import com.nocknock.domain.criteria.exception.CriteriaErrorCode;
import com.nocknock.domain.criteria.repository.CriteriaRepository;
import com.nocknock.domain.need.dto.request.CreateNeedRequest;
import com.nocknock.domain.need.dto.response.NeedResponse;
import com.nocknock.domain.need.exception.NeedConflictException;
import com.nocknock.domain.need.repository.NeedRepository;
import com.nocknock.domain.review.entity.Review;
import com.nocknock.domain.review.repository.ReviewRepository;
import com.nocknock.domain.review.repository.ReviewRequestRepository;
import com.nocknock.domain.review.service.ReviewExecutionService;
import com.nocknock.domain.user.repository.UserRepository;
import com.nocknock.global.exception.CustomException;
import com.nocknock.global.exception.GlobalErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;

@Service
@RequiredArgsConstructor
public class NeedService {

    private final UserRepository userRepository;
    private final CategoryRepository categoryRepository;
    private final CriteriaRepository criteriaRepository;
    private final NeedRepository needRepository;
    private final ReviewRepository reviewRepository;
    private final ReviewRequestRepository reviewRequestRepository;
    private final ReviewExecutionService reviewExecutionService;
    private final Clock clock;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public NeedResponse createNeed(
            long userId,
            CreateNeedRequest request
    ) {
        String content = NeedText.normalize(
                request.content()
        );

        if (request.categoryId() == null
                || request.categoryId() <= 0) {
            throw new CustomException(
                    GlobalErrorCode.BAD_REQUEST
            );
        }

        // 기준 저장과 같은 사용자 행을 먼저 잠근다.
        userRepository.findByIdForUpdate(userId)
                .orElseThrow(() ->
                        new CustomException(
                                GlobalErrorCode.UNAUTHORIZED
                        )
                );

        var category = categoryRepository.findById(
                request.categoryId()
        ).orElseThrow(() ->
                new CustomException(
                        CategoryErrorCode.CATEGORY_NOT_FOUND
                )
        );

        needRepository.findOpenNeedId(
                userId,
                category.getId()
        ).ifPresent(id -> {
            throw new NeedConflictException(id);
        });

        criteriaRepository.findSetIdForUpdate(
                userId,
                category.getId()
        ).orElseThrow(() ->
                new CustomException(
                        CriteriaErrorCode.REQUIRED_FOR_NEED
                )
        );

        var snapshot =
                reviewRequestRepository.findCriteriaSnapshot(
                        userId,
                        category.getId()
                ).orElseThrow(() ->
                        new CustomException(
                                CriteriaErrorCode.REQUIRED_FOR_NEED
                        )
                );

        var now = LocalDateTime.ofInstant(
                clock.instant().truncatedTo(ChronoUnit.MICROS),
                ZoneOffset.UTC
        );

        long needId;

        try {
            needId = needRepository.createNeed(
                    userId,
                    category.getId(),
                    content,
                    now
            );

        } catch (DuplicateKeyException exception) {
            var existing = needRepository.findOpenNeedId(
                    userId,
                    category.getId()
            );

            if (existing.isPresent()) {
                throw new NeedConflictException(
                        existing.get()
                );
            }

            throw exception;
        }

        var review = reviewRepository.saveAndFlush(
                new Review(
                        needId,
                        snapshot,
                        now
                )
        );

        reviewExecutionService.acceptInitialReview(
                review.getId()
        );

        return new NeedResponse(
                needId,
                category.getId(),
                category.getName(),
                content,
                "OPEN",
                now.toInstant(ZoneOffset.UTC),
                null,
                new NeedResponse.LatestReview(
                        review.getId(),
                        "PROCESSING",
                        null,
                        null,
                        null,
                        null,
                        now.toInstant(ZoneOffset.UTC),
                        null
                ),
                0
        );
    }
}