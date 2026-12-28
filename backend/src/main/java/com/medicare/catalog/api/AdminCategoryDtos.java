package com.medicare.catalog.api;

import io.swagger.v3.oas.annotations.media.Schema;

public final class AdminCategoryDtos {
    private AdminCategoryDtos() {}

    @Schema(name = "AdminCategory", description = "Administrative category")
    public record Response(long id, String name, boolean active, long version) {}
}
