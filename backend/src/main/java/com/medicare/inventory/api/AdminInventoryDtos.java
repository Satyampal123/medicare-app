package com.medicare.inventory.api;

import com.medicare.common.error.ApiErrorCode;
import com.medicare.common.error.ApiException;
import io.swagger.v3.oas.annotations.media.Schema;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Set;
import java.util.TreeMap;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

public final class AdminInventoryDtos {
    private AdminInventoryDtos() {}

    private static final JsonMapper INPUT = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY, DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();
    private static final Set<String> FIELDS = Set.of("version", "delta", "reason");

    @Schema(type = "integer", minimum = "0", maximum = "0")
    static final class Zero {}

    @Schema(name = "AdminInventoryAdjustment", additionalProperties = Schema.AdditionalPropertiesValue.FALSE,
            requiredProperties = {"version", "delta", "reason"})
    public record Adjustment(
            @Schema(type = "integer", format = "int64", minimum = "0", maximum = "9223372036854775807") long version,
            @Schema(type = "integer", format = "int32", minimum = "-2147483648", maximum = "2147483647",
                    not = Zero.class, description = "Nonzero change in whole packs. Negative removes stock.") int delta,
            @Schema(minLength = 1, maxLength = 300, description = "Nonblank after stripping surrounding whitespace") String reason) {

        static Adjustment parse(byte[] body) {
            JsonNode input;
            try {
                input = INPUT.readTree(body);
            } catch (JacksonException malformed) {
                throw new ApiException(ApiErrorCode.INVALID_INPUT);
            }
            if (input == null || !input.isObject() || !FIELDS.equals(input.propertyNames())) {
                throw new ApiException(ApiErrorCode.INVALID_INPUT);
            }
            var errors = new TreeMap<String, String>();
            var version = input.get("version");
            var delta = input.get("delta");
            var text = input.get("reason");
            if (!version.isIntegralNumber() || !version.canConvertToLong() || version.asLong() < 0) {
                errors.put("version", "Invalid value");
            }
            if (!delta.isIntegralNumber() || !delta.canConvertToInt() || delta.asInt() == 0) {
                errors.put("delta", "Invalid value");
            }
            String reason = text.isString() ? text.asString().strip() : "";
            if (reason.isEmpty() || reason.codePointCount(0, reason.length()) > 300
                    || !StandardCharsets.UTF_8.newEncoder().canEncode(reason)) {
                errors.put("reason", "Invalid value");
            }
            if (!errors.isEmpty()) throw new ApiException(ApiErrorCode.INVALID_INPUT, errors);
            return new Adjustment(version.asLong(), delta.asInt(), reason);
        }
    }

    @Schema(name = "AdminInventoryMovement")
    public record Movement(long id, long medicineId, String kind, int delta, int balance,
                           String reason, long actorId, Instant createdAt) {}

    @Schema(name = "AdminInventoryAdjustmentResponse")
    public record Response(Movement movement, int stock, long version) {}
}
