package com.medicare.catalog.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import tools.jackson.databind.annotation.JsonDeserialize;
import tools.jackson.databind.util.StdConverter;

public final class AdminCategoryDtos {
    private AdminCategoryDtos() {}

    @Schema(name = "AdminCategoryCreate", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
    public record Create(
            @Schema(description = "Nonblank name, at most 100 Unicode code points after stripping surrounding whitespace.",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            @NotBlank @JsonDeserialize(converter = StrictName.class) String name) {}

    // Prevent Jackson's scalar-to-string coercion. Let @NotBlank report invalid types on name.
    public static final class StrictName extends StdConverter<Object, String> {
        @Override public String convert(Object value) {
            return value instanceof String text ? text : null;
        }
    }

    @Schema(name = "AdminCategory", description = "Administrative category")
    public record Response(long id, String name, boolean active, long version) {}
}
