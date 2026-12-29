package com.medicare.catalog.api;

import com.medicare.common.error.ApiErrorCode;
import com.medicare.common.error.ApiException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.*;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import io.swagger.v3.oas.annotations.media.Schema;

public final class AdminMedicineDtos {
    private AdminMedicineDtos() {}

    private static final String PRICE = "^(0|[1-9][0-9]{0,9})(\\.[0-9]{1,2})?$";
    private static final Set<String> FIELDS = Set.of("categoryId", "sku", "name", "manufacturer",
            "pack", "description", "price", "requiresPrescription");
    // Reject repeated keys before they can be collapsed into a map. Keep this policy local to medicine writes.
    private static final JsonMapper INPUT = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY, DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    @Schema(name = "AdminMedicineCreate", additionalProperties = Schema.AdditionalPropertiesValue.FALSE,
            requiredProperties = {"categoryId", "sku", "name", "manufacturer", "pack", "description",
                    "price", "requiresPrescription"})
    public record Create(
            @Schema(type = "integer", format = "int64", minimum = "1", maximum = "9223372036854775807") long categoryId,
            @Schema(minLength = 1, maxLength = 64) String sku,
            @Schema(minLength = 1, maxLength = 160) String name,
            @Schema(minLength = 1, maxLength = 160) String manufacturer,
            @Schema(minLength = 1, maxLength = 100) String pack,
            @Schema(minLength = 1, description = "At most 65535 UTF-8 bytes after stripping") String description,
            @Schema(pattern = PRICE, description = "Positive INR per pack, 0.01 to 9999999999.99", example = "25.50") String price,
            boolean requiresPrescription) {

        static Create parse(byte[] body) {
            var input = object(body, FIELDS);
            var errors = new TreeMap<String, String>();
            var id = input.path("categoryId");
            if (!id.isIntegralNumber() || !id.canConvertToLong() || id.asLong() <= 0) {
                errors.put("categoryId", "Invalid value");
            }
            var flag = input.path("requiresPrescription");
            if (!flag.isBoolean()) errors.put("requiresPrescription", "Invalid value");
            String sku = text(input, "sku", 64, errors);
            String name = text(input, "name", 160, errors);
            String manufacturer = text(input, "manufacturer", 160, errors);
            String pack = text(input, "pack", 100, errors);
            String description = text(input, "description", 65535, errors);
            if (description.getBytes(StandardCharsets.UTF_8).length > 65535) errors.put("description", "Invalid value");
            var price = input.path("price");
            if (!validPrice(price)) {
                errors.put("price", "Invalid value");
            }
            if (!errors.isEmpty()) throw new ApiException(ApiErrorCode.INVALID_INPUT, errors);
            return new Create(id.asLong(), sku, name, manufacturer, pack, description, price.asString(), flag.asBoolean());
        }
    }

    @Schema(name = "AdminMedicineUpdate", additionalProperties = Schema.AdditionalPropertiesValue.FALSE,
            requiredProperties = {"version"}, minProperties = 2,
            description = "Expected version plus at least one editable field. Omit unchanged fields. Null is invalid.")
    public record Update(
            @Schema(type = "integer", format = "int64", minimum = "0", maximum = "9223372036854775807") long version,
            @Schema(type = "integer", format = "int64", minimum = "1", maximum = "9223372036854775807") Long categoryId,
            @Schema(minLength = 1, maxLength = 160) String name,
            @Schema(minLength = 1, maxLength = 160) String manufacturer,
            @Schema(minLength = 1, maxLength = 100) String pack,
            @Schema(minLength = 1, description = "At most 65535 UTF-8 bytes after stripping") String description,
            @Schema(pattern = PRICE, description = "Positive INR per pack, 0.01 to 9999999999.99", example = "25.50") String price,
            Boolean requiresPrescription, Boolean active) {
        private static final Set<String> ALLOWED = Set.of("version", "categoryId", "name", "manufacturer",
                "pack", "description", "price", "requiresPrescription", "active");

        static Update parse(byte[] body) {
            var input = object(body, ALLOWED);
            if (input.size() < 2 || input.propertyNames().stream().anyMatch(key -> input.path(key).isNull())) {
                throw new ApiException(ApiErrorCode.INVALID_INPUT);
            }
            var errors = new TreeMap<String, String>();
            var version = input.path("version");
            if (!version.isIntegralNumber() || !version.canConvertToLong() || version.asLong() < 0) {
                errors.put("version", "Invalid value");
            }
            var id = input.path("categoryId");
            if (input.has("categoryId") && (!id.isIntegralNumber() || !id.canConvertToLong() || id.asLong() <= 0)) {
                errors.put("categoryId", "Invalid value");
            }
            for (String field : List.of("requiresPrescription", "active")) {
                if (input.has(field) && !input.path(field).isBoolean()) errors.put(field, "Invalid value");
            }
            String name = input.has("name") ? text(input, "name", 160, errors) : null;
            String manufacturer = input.has("manufacturer") ? text(input, "manufacturer", 160, errors) : null;
            String pack = input.has("pack") ? text(input, "pack", 100, errors) : null;
            String description = input.has("description") ? text(input, "description", 65535, errors) : null;
            if (description != null && description.getBytes(StandardCharsets.UTF_8).length > 65535) {
                errors.put("description", "Invalid value");
            }
            var price = input.path("price");
            if (input.has("price") && !validPrice(price)) errors.put("price", "Invalid value");
            if (!errors.isEmpty()) throw new ApiException(ApiErrorCode.INVALID_INPUT, errors);
            return new Update(version.asLong(), input.has("categoryId") ? id.asLong() : null,
                    name, manufacturer, pack, description, input.has("price") ? price.asString() : null,
                    input.has("requiresPrescription") ? input.path("requiresPrescription").asBoolean() : null,
                    input.has("active") ? input.path("active").asBoolean() : null);
        }
    }

    private static boolean validPrice(JsonNode price) {
        return price.isString() && price.asString().matches(PRICE) && new BigDecimal(price.asString()).signum() > 0;
    }

    private static JsonNode object(byte[] body, Set<String> allowed) {
        JsonNode input;
        try {
            input = INPUT.readTree(body);
        } catch (JacksonException malformed) {
            throw new ApiException(ApiErrorCode.INVALID_INPUT);
        }
        if (input == null || !input.isObject() || !allowed.containsAll(input.propertyNames())) {
            throw new ApiException(ApiErrorCode.INVALID_INPUT);
        }
        return input;
    }

    private static String text(JsonNode input, String field, int limit, Map<String, String> errors) {
        var node = input.path(field);
        String value = node.isString() ? node.asString().strip() : "";
        if (value.isEmpty() || value.codePointCount(0, value.length()) > limit
                || !StandardCharsets.UTF_8.newEncoder().canEncode(value)) {
            errors.put(field, "Invalid value");
        }
        return value;
    }

    @Schema(name = "AdminMedicine", description = "Administrative medicine record with exact stock in packs")
    public record Response(
            long id, long categoryId, String categoryName, String sku, String name,
            String manufacturer, String pack, String description,
            @Schema(description = "Currently always null", types = {"string", "null"}) String imageUrl,
            @Schema(description = "INR string with two decimal places", example = "45.50") String price,
            int stock, boolean requiresPrescription, boolean active, long version) {}
}
