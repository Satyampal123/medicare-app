package com.medicare.catalog.application;

import com.medicare.catalog.api.CategoryDtos.Summary;
import com.medicare.catalog.persistence.CategoryRepository;
import com.medicare.common.api.PageResponse;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CategoryQueryService {
    private final CategoryRepository categories;

    public CategoryQueryService(CategoryRepository categories) {
        this.categories = categories;
    }

    @Transactional(readOnly = true)
    public PageResponse<Summary> list(int page, int size) {
        var request = PageRequest.of(page, size, Sort.by("name", "id"));
        return PageResponse.from(categories.findByActiveTrue(request)
                .map(category -> new Summary(category.id(), category.name())));
    }
}
