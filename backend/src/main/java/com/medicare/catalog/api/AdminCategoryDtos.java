package com.medicare.catalog.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import java.math.BigInteger;
import java.util.Map;
import java.util.Set;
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

    @Schema(name = "AdminCategoryUpdate", additionalProperties = Schema.AdditionalPropertiesValue.FALSE,
            description = "Supply the current version and at least one of name or active. Omit unchanged fields. Null is invalid.")
    @JsonDeserialize(converter = UpdateReader.class)
    public record Update(
            @Schema(minimum = "0", requiredMode = Schema.RequiredMode.REQUIRED) long version,
            @Schema(description = "Nonblank, at most 100 Unicode code points after stripping whitespace") String name,
            Boolean active) {}

    // Inspect the raw JSON types before scalar conversion. Only omission may produce a null edit.
    public static final class UpdateReader extends StdConverter<Map<String, Object>, Update> {
        @Override public Update convert(Map<String, Object> fields) {
            Object version = fields.get("version");
            Object name = fields.get("name");
            Object active = fields.get("active");
            if (!Set.of("version", "name", "active").containsAll(fields.keySet())
                    || !(version instanceof Integer || version instanceof Long
                            || version instanceof BigInteger big && big.bitLength() <= 63)
                    || ((Number) version).longValue() < 0
                    || fields.containsKey("name") && !(name instanceof String)
                    || fields.containsKey("active") && !(active instanceof Boolean)
                    || name == null && active == null) {
                throw new IllegalArgumentException("Invalid category update");
            }
            return new Update(((Number) version).longValue(), (String) name, (Boolean) active);
        }
    }

    @Schema(name = "AdminCategory", description = "Administrative category")
    public record Response(long id, String name, boolean active, long version) {}
}
