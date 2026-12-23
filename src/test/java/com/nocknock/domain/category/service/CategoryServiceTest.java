package com.nocknock.domain.category.service;

import com.nocknock.domain.category.dto.response.CategoryResponse.RecommendedChipResponse;
import com.nocknock.domain.category.entity.Category;
import com.nocknock.domain.category.entity.Category.RecommendedChip;
import com.nocknock.domain.category.repository.CategoryRepository;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static com.nocknock.domain.category.entity.Category.ChipType.AVOID;
import static com.nocknock.domain.category.entity.Category.ChipType.MUST_HAVE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CategoryServiceTest {

    private final CategoryRepository repository = mock(CategoryRepository.class);
    private final CategoryService service = new CategoryService(repository);

    @Test
    void returnsEmptyListWhenNoCategoriesExist() {
        when(repository.findAllByOrderByIdAsc()).thenReturn(List.of());

        assertTrue(service.getCategories().categories().isEmpty());
        verify(repository).findAllByOrderByIdAsc();
    }

    @Test
    void sortsChipsByTypeAndOrderWithoutChangingStoredList() {
        List<RecommendedChip> chips = new ArrayList<>(List.of(
                new RecommendedChip(AVOID, 2, "광택 있는 소재"),
                new RecommendedChip(MUST_HAVE, 2, "물세탁 가능"),
                new RecommendedChip(AVOID, 1, "큰 로고"),
                new RecommendedChip(MUST_HAVE, 1, "거위털 충전재")
        ));
        List<RecommendedChip> original = List.copyOf(chips);
        Category category = category(42L, "숏패딩", chips);
        when(repository.findAllByOrderByIdAsc()).thenReturn(List.of(category));

        var response = service.getCategories().categories().getFirst();

        assertEquals(42L, response.categoryId());
        assertEquals("숏패딩", response.name());
        assertEquals(List.of(
                new RecommendedChipResponse(MUST_HAVE, 1, "거위털 충전재"),
                new RecommendedChipResponse(MUST_HAVE, 2, "물세탁 가능"),
                new RecommendedChipResponse(AVOID, 1, "큰 로고"),
                new RecommendedChipResponse(AVOID, 2, "광택 있는 소재")
        ), response.recommendedChips());
        assertEquals(original, chips);
    }

    @Test
    void includesCategoryWithNoRecommendedChips() {
        Category category = category(55L, "독서등", List.of());
        when(repository.findAllByOrderByIdAsc()).thenReturn(List.of(category));

        var response = service.getCategories().categories();

        assertEquals(1, response.size());
        assertEquals("독서등", response.getFirst().name());
        assertTrue(response.getFirst().recommendedChips().isEmpty());
    }

    private Category category(Long id, String name, List<RecommendedChip> chips) {
        Category category = mock(Category.class);
        when(category.getId()).thenReturn(id);
        when(category.getName()).thenReturn(name);
        when(category.getRecommendedChips()).thenReturn(chips);
        return category;
    }
}