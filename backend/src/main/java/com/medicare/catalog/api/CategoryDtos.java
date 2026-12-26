package com.medicare.catalog.api;

import io.swagger.v3.oas.annotations.media.Schema;

public final class CategoryDtos {
    private CategoryDtos() {}

    @Schema(name = "CategorySummary", description = "Active category")
    public record Summary(long id, String name) {}
}
