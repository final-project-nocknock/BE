package com.nocknock.domain.category.service;

import com.nocknock.domain.category.entity.Category;
import com.nocknock.domain.category.repository.CategoryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class CategoryDataValidator implements ApplicationRunner {

    private final CategoryRepository categoryRepository;

    @Override
    @Transactional(readOnly = true)
    public void run(ApplicationArguments args) {
        // Mapping failures must also propagate to prevent readiness.
        for (Category category : categoryRepository.findAllByOrderByIdAsc()) {
            var chips = category.getRecommendedChips();
            if (chips == null || chips.stream().anyMatch(chip ->
                    chip == null || chip.type() == null || chip.order() < 1
                            || chip.content() == null || chip.content().isBlank())) {
                throw new IllegalStateException(
                        "Invalid recommended chips for category id=" + category.getId());
            }
        }
    }
}
