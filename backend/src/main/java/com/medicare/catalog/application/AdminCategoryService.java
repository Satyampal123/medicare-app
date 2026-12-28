package com.medicare.catalog.application;

import com.medicare.catalog.api.AdminCategoryDtos.Response;
import com.medicare.catalog.persistence.CategoryRepository;
import com.medicare.common.api.PageResponse;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminCategoryService {
    private final CategoryRepository categories;

    public AdminCategoryService(CategoryRepository categories) {
        this.categories = categories;
    }

    @Transactional(readOnly = true)
    public PageResponse<Response> list(int page, int size, Boolean active) {
        var request = PageRequest.of(page, size, Sort.by("name", "id"));
        var result = active == null ? categories.findAll(request) : categories.findByActive(active, request);
        return PageResponse.from(result.map(category -> new Response(
                category.id(), category.name(), category.active(), category.version())));
    }
}
