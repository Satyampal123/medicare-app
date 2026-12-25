package com.medicare.common.error;

import com.fasterxml.jackson.annotation.JsonValue;
import org.springframework.http.HttpStatus;

public enum ApiErrorCode {
    INVALID_INPUT("INVALID_INPUT", HttpStatus.BAD_REQUEST, "Check your input and try again."),
    VALIDATION_FAILED("VALIDATION_FAILED", HttpStatus.BAD_REQUEST, "One or more fields are invalid."),
    UNAUTHORIZED("UNAUTHORIZED", HttpStatus.UNAUTHORIZED, "Invalid credentials or expired access."),
    FORBIDDEN("FORBIDDEN", HttpStatus.FORBIDDEN, "Access denied."),
    RESOURCE_NOT_FOUND("RESOURCE_NOT_FOUND", HttpStatus.NOT_FOUND, "Resource not found."),
    RESOURCE_CONFLICT("RESOURCE_CONFLICT", HttpStatus.CONFLICT,
            "The operation conflicts with the current resource state."),
    EMAIL_EXISTS("EMAIL_EXISTS", HttpStatus.CONFLICT, "Email already registered."),
    VERSION_CONFLICT("VERSION_CONFLICT", HttpStatus.CONFLICT, "This record has changed. Refresh and try again."),
    UNSUPPORTED_MEDIA("UNSUPPORTED_MEDIA", HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Expected JSON."),
    INTERNAL_SERVER_ERROR("SERVER_ERROR", HttpStatus.INTERNAL_SERVER_ERROR, "Request failed.");

    private final String externalCode;
    private final HttpStatus status;
    private final String defaultMessage;

    ApiErrorCode(String externalCode, HttpStatus status, String defaultMessage) {
        this.externalCode = externalCode;
        this.status = status;
        this.defaultMessage = defaultMessage;
    }

    @JsonValue
    public String externalCode() { return externalCode; }
    public HttpStatus status() { return status; }
    public String defaultMessage() { return defaultMessage; }
}
