package com.nocknock.domain.criteria.service;

import com.nocknock.domain.category.entity.Category;
import com.nocknock.domain.category.exception.CategoryErrorCode;
import com.nocknock.domain.category.repository.CategoryRepository;
import com.nocknock.domain.criteria.dto.request.UpdateCriteriaRequest;
import com.nocknock.domain.criteria.dto.response.CriteriaListResponse;
import com.nocknock.domain.criteria.dto.response.CriteriaResponse;
import com.nocknock.domain.criteria.exception.CriteriaErrorCode;
import com.nocknock.domain.criteria.repository.CriteriaRepository;
import com.nocknock.domain.user.repository.UserRepository;
import com.nocknock.global.exception.CustomException;
import com.nocknock.global.exception.GlobalErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CriteriaService {

    private static final int MIN_BUDGET = 1_000;
    private static final int MAX_ITEMS_PER_TYPE = 5;
    private static final int MAX_CONTENT_LENGTH = 20;

    private static final Set<String> CONDITION_TYPES =
            Set.of("MUST_HAVE", "AVOID");

    private static final Set<String> SOURCES =
            Set.of("CHIP", "CUSTOM");

    private final CriteriaRepository criteriaRepository;
    private final CategoryRepository categoryRepository;
    private final UserRepository userRepository;
    private final Clock clock;

    public CriteriaListResponse getCriteria(long userId) {
        return CriteriaListResponse.from(
                criteriaRepository.findAll(userId)
        );
    }

    public CriteriaResponse getCriteria(long userId, long categoryId) {
        getCategory(categoryId);

        return criteriaRepository.findByCategory(userId, categoryId)
                .orElseThrow(() -> new CustomException(
                        CriteriaErrorCode.CRITERIA_NOT_FOUND
                ));
    }

    @Transactional
    public CriteriaResponse updateCriteria(
            long userId,
            long categoryId,
            UpdateCriteriaRequest request
    ) {
        // 기준이 아직 없는 최초 저장 요청도 같은 사용자 행으로 직렬화한다.
        userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new CustomException(
                        GlobalErrorCode.UNAUTHORIZED
                ));

        Category category = getCategory(categoryId);
        List<UpdateCriteriaRequest.Item> items =
                validateAndNormalize(request, category);

        Long setId = criteriaRepository
                .findSetIdForUpdate(userId, categoryId)
                .orElse(null);

        LocalDateTime now = LocalDateTime.ofInstant(
                clock.instant(), ZoneOffset.UTC
        );

        if (setId == null) {
            criteriaRepository.createSet(
                    userId, categoryId, request.budgetMax(), now
            );

            setId = criteriaRepository
                    .findSetIdForUpdate(userId, categoryId)
                    .orElseThrow(() -> new CustomException(
                            GlobalErrorCode.INTERNAL_SERVER_ERROR
                    ));
        }

        try {
            criteriaRepository.updateCriteria(
                    setId, request.budgetMax(), items, now
            );
        } catch (DuplicateKeyException exception) {
            throw new CustomException(
                    CriteriaErrorCode.DUPLICATE_CONTENT
            );
        }

        return criteriaRepository.findByCategory(userId, categoryId)
                .orElseThrow(() -> new CustomException(
                        GlobalErrorCode.INTERNAL_SERVER_ERROR
                ));
    }

    private Category getCategory(long categoryId) {
        if (categoryId <= 0) {
            throw new CustomException(GlobalErrorCode.BAD_REQUEST);
        }

        return categoryRepository.findById(categoryId)
                .orElseThrow(() -> new CustomException(
                        CategoryErrorCode.CATEGORY_NOT_FOUND
                ));
    }

    private List<UpdateCriteriaRequest.Item> validateAndNormalize(
            UpdateCriteriaRequest request,
            Category category
    ) {
        if (request.budgetMax() == null
                || request.budgetMax() < MIN_BUDGET
                || request.items() == null
                || request.items().size() > MAX_ITEMS_PER_TYPE * 2) {
            throw invalidCriteria();
        }

        List<UpdateCriteriaRequest.Item> items = request.items().stream()
                .map(item -> {
                    if (item == null
                            || item.conditionType() == null
                            || !CONDITION_TYPES.contains(item.conditionType())
                            || item.source() == null
                            || !SOURCES.contains(item.source())
                            || item.content() == null
                            || item.sortOrder() == null) {
                        throw invalidCriteria();
                    }

                    String content = item.content().strip();

                    int length = content.codePointCount(0, content.length());

                    if (content.isBlank()
                            || length > MAX_CONTENT_LENGTH
                            || item.sortOrder() < 1
                            || item.sortOrder() > MAX_ITEMS_PER_TYPE) {
                        throw invalidCriteria();
                    }

                    return new UpdateCriteriaRequest.Item(
                            item.conditionType(),
                            content,
                            item.source(),
                            item.sortOrder()
                    );
                })
                .toList();

        Set<String> contents = new HashSet<>();

        for (var item : items) {
            if (!contents.add(item.content())) {
                throw new CustomException(
                        CriteriaErrorCode.DUPLICATE_CONTENT
                );
            }

            if ("CHIP".equals(item.source())) {
                boolean validChip = category.getRecommendedChips().stream()
                        .anyMatch(chip ->
                                chip.type().name().equals(item.conditionType())
                                        && chip.content().equals(item.content())
                        );

                if (!validChip) {
                    throw new CustomException(
                            CriteriaErrorCode.INVALID_CHIP
                    );
                }
            }
        }

        for (String type : CONDITION_TYPES) {
            List<Integer> orders = items.stream()
                    .filter(item -> type.equals(item.conditionType()))
                    .map(UpdateCriteriaRequest.Item::sortOrder)
                    .sorted()
                    .toList();

            if (orders.size() > MAX_ITEMS_PER_TYPE) {
                throw invalidCriteria();
            }

            for (int index = 0; index < orders.size(); index++) {
                if (orders.get(index) != index + 1) {
                    throw invalidCriteria();
                }
            }
        }

        return items;
    }

    private CustomException invalidCriteria() {
        return new CustomException(
                CriteriaErrorCode.INVALID_CRITERIA
        );
    }
}