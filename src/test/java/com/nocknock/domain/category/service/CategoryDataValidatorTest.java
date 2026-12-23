package com.nocknock.domain.category.service;

import com.nocknock.domain.category.entity.Category;
import com.nocknock.domain.category.entity.Category.RecommendedChip;
import com.nocknock.domain.category.repository.CategoryRepository;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

import static com.nocknock.domain.category.entity.Category.ChipType.MUST_HAVE;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CategoryDataValidatorTest {

    private final CategoryRepository repository = mock(CategoryRepository.class);
    private final CategoryDataValidator validator = new CategoryDataValidator(repository);

    @Test
    void acceptsEmptyDatabaseAndEmptyOrValidChipLists() {
        when(repository.findAllByOrderByIdAsc()).thenReturn(List.of());
        assertDoesNotThrow(() -> validator.run(null));
        stubCategories(category(List.of()),
                category(List.of(new RecommendedChip(MUST_HAVE, 1, "사용자 정의 문구"))));
        assertDoesNotThrow(() -> validator.run(null));
    }

    @Test
    void rejectsNullChipEvenAlongsideHealthyCategory() {
        stubCategories(category(List.of(new RecommendedChip(MUST_HAVE, 1, "정상"))),
                category(Arrays.asList((RecommendedChip) null)));
        var error = assertThrows(IllegalStateException.class, () -> validator.run(null));
        assertTrue(error.getMessage().contains("id=42"));
    }

    @Test
    void rejectsMissingOrInvalidChipFields() {
        for (RecommendedChip chip : List.of(
                new RecommendedChip(null, 1, "문구"),
                new RecommendedChip(MUST_HAVE, 0, "문구"),
                new RecommendedChip(MUST_HAVE, -1, "문구"),
                new RecommendedChip(MUST_HAVE, 1, null),
                new RecommendedChip(MUST_HAVE, 1, "  "))) {
            stubCategories(category(List.of(chip)));
            assertThrows(IllegalStateException.class, () -> validator.run(null));
        }
        stubCategories(category(null));
        assertThrows(IllegalStateException.class, () -> validator.run(null));
    }

    @Test
    void propagatesJsonMappingFailureToAbortStartup() {
        var failure = new IllegalArgumentException("JSON mapping failed");
        when(repository.findAllByOrderByIdAsc()).thenThrow(failure);
        assertSame(failure, assertThrows(IllegalArgumentException.class,
                () -> validator.run(null)));
    }

    private void stubCategories(Category... categories) {
        when(repository.findAllByOrderByIdAsc()).thenReturn(List.of(categories));
    }

    private Category category(List<RecommendedChip> chips) {
        Category category = mock(Category.class);
        when(category.getId()).thenReturn(42L);
        when(category.getRecommendedChips()).thenReturn(chips);
        return category;
    }
}
