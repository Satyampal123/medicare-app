package com.medicare.common.api;

import com.medicare.common.error.ApiErrorCode;
import com.medicare.common.error.ApiException;
import java.util.Map;

public record Pagination(int page, int size) {
    public static Pagination parse(String page, String size) {
        int index = number("page", page, 0);
        int limit = number("size", size, 20);
        if (limit < 1 || limit > 100) throw invalid("size");
        // JPA offsets must fit a signed int.
        if ((long) index * limit > Integer.MAX_VALUE) throw invalid("page");
        return new Pagination(index, limit);
    }

    private static int number(String field, String value, int fallback) {
        if (value == null) return fallback;
        if (!value.matches("[0-9]+")) throw invalid(field);
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException overflow) {
            throw invalid(field);
        }
    }

    private static ApiException invalid(String field) {
        return new ApiException(ApiErrorCode.INVALID_INPUT, Map.of(field, "Invalid value"));
    }
}
