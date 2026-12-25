package com.medicare.common.error;

import java.util.Map;
import java.util.Objects;

public final class ApiException extends RuntimeException {
    private final ApiErrorCode errorCode;
    private final Map<String, String> fieldErrors;

    public ApiException(ApiErrorCode errorCode) {
        this(errorCode, Map.of());
    }

    /** Supply only public field names and safe validation messages, never rejected values. */
    public ApiException(ApiErrorCode errorCode, Map<String, String> fieldErrors) {
        super(Objects.requireNonNull(errorCode, "errorCode").defaultMessage());
        this.errorCode = errorCode;
        if (fieldErrors == null) {
            this.fieldErrors = Map.of();
            return;
        }
        fieldErrors.forEach((field, message) -> {
            if (field == null || field.isBlank() || message == null || message.isBlank()) {
                throw new IllegalArgumentException("Field names and messages must be nonblank");
            }
        });
        this.fieldErrors = Map.copyOf(fieldErrors);
    }

    public ApiErrorCode errorCode() { return errorCode; }
    public Map<String, String> fieldErrors() { return fieldErrors; }
}
