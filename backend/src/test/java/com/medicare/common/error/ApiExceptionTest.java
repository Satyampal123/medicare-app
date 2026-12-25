package com.medicare.common.error;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.ObjectMapper;

class ApiExceptionTest {
    @ParameterizedTest
    @CsvSource({
        "INVALID_INPUT, INVALID_INPUT, 400, Check your input and try again.",
        "VALIDATION_FAILED, VALIDATION_FAILED, 400, One or more fields are invalid.",
        "UNAUTHORIZED, UNAUTHORIZED, 401, Invalid credentials or expired access.",
        "FORBIDDEN, FORBIDDEN, 403, Access denied.",
        "RESOURCE_NOT_FOUND, RESOURCE_NOT_FOUND, 404, Resource not found.",
        "RESOURCE_CONFLICT, RESOURCE_CONFLICT, 409, The operation conflicts with the current resource state.",
        "EMAIL_EXISTS, EMAIL_EXISTS, 409, Email already registered.",
        "VERSION_CONFLICT, VERSION_CONFLICT, 409, This record has changed. Refresh and try again.",
        "UNSUPPORTED_MEDIA, UNSUPPORTED_MEDIA, 415, Expected JSON.",
        "INTERNAL_SERVER_ERROR, SERVER_ERROR, 500, Request failed."
    })
    void exposesApprovedDefinition(ApiErrorCode code, String external, int status, String message) {
        assertEquals(external, code.externalCode());
        assertEquals(status, code.status().value());
        assertEquals(message, code.defaultMessage());
        var failure = new ApiException(code);
        assertSame(code, failure.errorCode());
        assertEquals(message, failure.getMessage());
        assertTrue(failure.fieldErrors().isEmpty());
    }

    @Test
    void serializesServerErrorWithExistingExternalCode() {
        assertEquals("\"SERVER_ERROR\"", new ObjectMapper().writeValueAsString(ApiErrorCode.INTERNAL_SERVER_ERROR));
    }

    @Test
    void requiresErrorCode() {
        assertThrows(NullPointerException.class, () -> new ApiException(null));
        assertThrows(NullPointerException.class, () -> new ApiException(null, Map.of()));
    }

    @Test
    void treatsNullMapAsEmpty() {
        assertEquals(Map.of(), new ApiException(ApiErrorCode.INVALID_INPUT, null).fieldErrors());
    }

    @Test
    void takesImmutableSnapshotWithoutChangingDefaultMessage() {
        var fields = new HashMap<>(Map.of("name", "Invalid value"));
        var failure = new ApiException(ApiErrorCode.INVALID_INPUT, fields);
        fields.clear();
        assertEquals(Map.of("name", "Invalid value"), failure.fieldErrors());
        assertThrows(UnsupportedOperationException.class, () -> failure.fieldErrors().clear());
        assertEquals("Check your input and try again.", failure.getMessage());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t\n"})
    void rejectsInvalidNamesAndMessages(String invalid) {
        var fields = new HashMap<String, String>();
        fields.put(invalid, "Invalid value");
        assertThrows(IllegalArgumentException.class, () -> new ApiException(ApiErrorCode.INVALID_INPUT, fields));
        fields.clear();
        fields.put("name", invalid);
        assertThrows(IllegalArgumentException.class, () -> new ApiException(ApiErrorCode.INVALID_INPUT, fields));
    }
}
