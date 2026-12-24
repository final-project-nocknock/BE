package com.nocknock.domain.need.service;

import com.nocknock.domain.category.entity.Category;
import com.nocknock.domain.category.repository.CategoryRepository;
import com.nocknock.domain.criteria.repository.CriteriaRepository;
import com.nocknock.domain.need.client.GeminiClassificationClient;
import com.nocknock.domain.need.dto.response.NeedClassificationResponse;
import com.nocknock.domain.need.repository.NeedRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class NeedClassificationService {

    private final CategoryRepository categoryRepository;
    private final CriteriaRepository criteriaRepository;
    private final NeedRepository needRepository;
    private final GeminiClassificationClient classificationClient;

    public NeedClassificationResponse classifyNeed(
            long userId,
            String content
    ) {
        String normalized = NeedText.normalize(content);

        List<Category> categories =
                categoryRepository.findAllByOrderByIdAsc();

        if (categories.isEmpty()) {
            return response(userId, null, "KEYWORD");
        }

        Optional<Long> selected;

        try {
            selected = classificationClient.classify(
                    normalized,
                    categories.stream()
                            .map(category ->
                                    new GeminiClassificationClient.CategoryOption(
                                            category.getId(),
                                            category.getName()
                                    )
                            )
                            .toList()
            );

            if (selected.isPresent()
                    && categories.stream().noneMatch(
                    category -> category.getId()
                            .equals(selected.get())
            )) {
                throw new IllegalStateException(
                        "지원하지 않는 품목 ID입니다."
                );
            }

        } catch (RuntimeException exception) {
            String text = normalized.toLowerCase(Locale.ROOT);

            List<Category> matches = categories.stream()
                    .filter(category ->
                            category.getClassificationKeywords().stream()
                                    .filter(keyword ->
                                            keyword != null
                                                    && !keyword.isBlank()
                                    )
                                    .anyMatch(keyword ->
                                            text.contains(
                                                    keyword.strip()
                                                            .toLowerCase(Locale.ROOT)
                                            )
                                    )
                    )
                    .toList();

            Category category = matches.size() == 1
                    ? matches.getFirst()
                    : null;

            return response(userId, category, "KEYWORD");
        }

        Long categoryId = selected.orElse(null);

        Category category = categories.stream()
                .filter(value ->
                        value.getId().equals(categoryId)
                )
                .findFirst()
                .orElse(null);

        return response(userId, category, "LLM");
    }

    private NeedClassificationResponse response(
            long userId,
            Category category,
            String method
    ) {
        if (category == null) {
            return new NeedClassificationResponse(
                    false,
                    null,
                    false,
                    null,
                    method
            );
        }

        return new NeedClassificationResponse(
                true,
                new NeedClassificationResponse.CategorySummary(
                        category.getId(),
                        category.getName()
                ),
                criteriaRepository.findByCategory(
                        userId,
                        category.getId()
                ).isPresent(),
                needRepository.findOpenNeedId(
                        userId,
                        category.getId()
                ).orElse(null),
                method
        );
    }
}