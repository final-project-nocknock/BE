package com.nocknock.domain.category.service;

import com.nocknock.domain.category.dto.response.CategoryListResponse;
import com.nocknock.domain.category.dto.response.CategoryResponse;
import com.nocknock.domain.category.dto.response.CategoryResponse.RecommendedChipResponse;
import com.nocknock.domain.category.entity.Category;
import com.nocknock.domain.category.entity.Category.ChipType;
import com.nocknock.domain.category.entity.Category.RecommendedChip;
import com.nocknock.domain.category.repository.CategoryRepository;
import java.util.Comparator;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CategoryService {

    private static final Comparator<RecommendedChip> CHIP_ORDER =
            Comparator
                    .comparingInt((RecommendedChip chip) ->
                            chip.type() == ChipType.MUST_HAVE ? 0 : 1)
                    .thenComparingInt(RecommendedChip::order);

    private final CategoryRepository categoryRepository;

    public CategoryListResponse getCategories() {
        List<CategoryResponse> categories = categoryRepository
                .findAllByOrderByIdAsc()
                .stream()
                .map(this::toCategoryResponse)
                .toList();

        return new CategoryListResponse(categories);
    }

    private CategoryResponse toCategoryResponse(Category category) {
        List<RecommendedChipResponse> recommendedChips = category
                .getRecommendedChips()
                .stream()
                .sorted(CHIP_ORDER)
                .map(chip -> new RecommendedChipResponse(
                        chip.type(),
                        chip.order(),
                        chip.content()
                ))
                .toList();

        return new CategoryResponse(
                category.getId(),
                category.getName(),
                recommendedChips
        );
    }
}