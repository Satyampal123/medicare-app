package com.medicare.catalog.application;

import com.medicare.audit.application.AuditWriter;
import com.medicare.audit.domain.AuditAction;
import com.medicare.catalog.api.AdminCategoryDtos.Response;
import com.medicare.catalog.domain.Category;
import com.medicare.catalog.persistence.CategoryRepository;
import com.medicare.common.api.PageResponse;
import com.medicare.common.error.ApiErrorCode;
import com.medicare.common.error.ApiException;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminCategoryService {
    private final CategoryRepository categories;
    private final AuditWriter audit;

    public AdminCategoryService(CategoryRepository categories, AuditWriter audit) {
        this.categories = categories;
        this.audit = audit;
    }

    @Transactional
    public Response create(String name) {
        Category category;
        try {
            category = new Category(name);
        } catch (IllegalArgumentException invalidName) {
            throw new ApiException(ApiErrorCode.INVALID_INPUT, Map.of("name", "Invalid value"));
        }
        var saved = categories.saveAndFlush(category);
        audit.recordSuccess(AuditAction.CATEGORY_CREATED, saved.id());
        return response(saved);
    }

    @Transactional(readOnly = true)
    public PageResponse<Response> list(int page, int size, Boolean active) {
        var request = PageRequest.of(page, size, Sort.by("name", "id"));
        var result = active == null ? categories.findAll(request) : categories.findByActive(active, request);
        return PageResponse.from(result.map(AdminCategoryService::response));
    }

    private static Response response(Category category) {
        return new Response(category.id(), category.name(), category.active(), category.version());
    }
}
