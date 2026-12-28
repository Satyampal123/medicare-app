package com.medicare.catalog.application;

import com.medicare.audit.application.AuditWriter;
import com.medicare.audit.domain.AuditAction;
import com.medicare.catalog.api.AdminCategoryDtos.Response;
import com.medicare.catalog.api.AdminCategoryDtos.Update;
import com.medicare.catalog.domain.Category;
import com.medicare.catalog.persistence.CategoryRepository;
import com.medicare.catalog.persistence.MedicineRepository;
import com.medicare.common.api.PageResponse;
import com.medicare.common.error.ApiErrorCode;
import com.medicare.common.error.ApiException;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminCategoryService {
    private final CategoryRepository categories;
    private final AuditWriter audit;

    private final MedicineRepository medicines;

    public AdminCategoryService(CategoryRepository categories, AuditWriter audit, MedicineRepository medicines) {
        this.categories = categories;
        this.audit = audit;
        this.medicines = medicines;
    }

    // A nonlocking reference read must see commits made while waiting for the category lock.
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Response update(long id, Update request) {
        boolean deactivate = Boolean.FALSE.equals(request.active());
        var category = (deactivate ? categories.findByIdForUpdate(id) : categories.findById(id))
                .orElseThrow(() -> new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND));
        if (category.version() != request.version()) throw new ApiException(ApiErrorCode.VERSION_CONFLICT);

        String previous = category.name();
        if (request.name() != null) {
            try {
                category.rename(request.name());
            } catch (IllegalArgumentException invalidName) {
                throw new ApiException(ApiErrorCode.INVALID_INPUT, Map.of("name", "Invalid value"));
            }
        }
        boolean renamed = !previous.equals(category.name());
        boolean toggled = request.active() != null && category.active() != request.active();
        if (!renamed && !toggled) return response(category);
        if (toggled && deactivate) {
            if (medicines.existsByCategoryIdAndActiveTrue(id)) throw new ApiException(ApiErrorCode.RESOURCE_CONFLICT);
            category.deactivate();
        } else if (toggled) {
            category.activate();
        }
        categories.flush();
        if (renamed) audit.recordSuccess(AuditAction.CATEGORY_RENAMED, id);
        if (toggled) audit.recordSuccess(deactivate ? AuditAction.CATEGORY_DEACTIVATED : AuditAction.CATEGORY_ACTIVATED, id);
        return response(category);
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
