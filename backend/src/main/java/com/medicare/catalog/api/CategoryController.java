package com.medicare.catalog.api;

import com.medicare.catalog.api.CategoryDtos.Summary;
import com.medicare.catalog.application.CategoryQueryService;
import com.medicare.common.api.PageResponse;
import com.medicare.common.api.Pagination;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CategoryController {
    private final CategoryQueryService categories;

    public CategoryController(CategoryQueryService categories) {
        this.categories = categories;
    }

    @GetMapping("/api/v1/categories")
    public PageResponse<Summary> list(@RequestParam(required = false) String page,
                                      @RequestParam(required = false) String size) {
        var pagination = Pagination.parse(page, size);
        return categories.list(pagination.page(), pagination.size());
    }
}
