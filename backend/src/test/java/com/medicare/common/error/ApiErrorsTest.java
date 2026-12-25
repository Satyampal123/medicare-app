package com.medicare.common.error;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.medicare.common.request.CorrelationIdFilter;
import com.medicare.common.request.RequestIds;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import tools.jackson.databind.ObjectMapper;

class ApiErrorsTest {
    private final ObjectMapper json = new ObjectMapper();
    private final ApiErrors errors = new ApiErrors(json);

    @RestController
    class FailureController {
        private final Exception failure;

        FailureController(Exception failure) { this.failure = failure; }

        @GetMapping("/failure")
        public void fail() throws Exception { throw failure; }
    }

    private MockHttpServletResponse mvc(Exception failure) throws Exception {
        String client = UUID.randomUUID().toString();
        var result = MockMvcBuilders.standaloneSetup(new FailureController(failure))
                .setControllerAdvice(errors)
                .addFilters(new CorrelationIdFilter())
                .build().perform(get("/failure").header(RequestIds.HEADER, client)).andReturn();
        String id = RequestIds.get(result.getRequest()).orElseThrow().toString();
        assertNotEquals(client, id);
        assertEquals(id, result.getResponse().getHeader(RequestIds.HEADER));
        return result.getResponse();
    }

    private void assertProblem(MockHttpServletResponse response, int status, String code,
                               String message, Map<String, String> fields) throws Exception {
        assertEquals(status, response.getStatus());
        String id = response.getHeader(RequestIds.HEADER);
        assertNotNull(id);
        assertEquals(List.of(id), response.getHeaders(RequestIds.HEADER));
        assertEquals(4, UUID.fromString(id).version());
        assertEquals(Map.of("code", code, "message", message, "fieldErrors", fields, "requestId", id),
                json.readValue(response.getContentAsByteArray(), Map.class));
    }

    @Test
    void preservesExistingMvcMappingsWithoutInternalDetails() throws Exception {
        String internal = "private diagnostic sentinel";
        assertProblem(mvc(new IllegalArgumentException(internal)), 400, "INVALID_INPUT",
                "Check your input and try again.", Map.of());
        assertProblem(mvc(new BadCredentialsException(internal)), 401, "UNAUTHORIZED",
                "Invalid credentials or expired access.", Map.of());
        assertProblem(mvc(new DataIntegrityViolationException(internal, new SQLException(internal, "23000", 1062))),
                500, "SERVER_ERROR", "Request failed.", Map.of());
        assertProblem(mvc(new HttpMediaTypeNotSupportedException(internal)), 415, "UNSUPPORTED_MEDIA",
                "Expected JSON.", Map.of());
        assertProblem(mvc(new IllegalStateException(internal)), 500, "SERVER_ERROR", "Request failed.", Map.of());
    }

    @Test
    void mvcReturnsSafeNotFoundProblemForMissingResource() throws Exception {
        String marker = "private-diagnostic-sentinel";
        String path = "assets/" + marker + ".png";
        var failure = new NoResourceFoundException(HttpMethod.GET, path, "/" + path);
        var response = mvc(failure);

        assertProblem(response, 404, "RESOURCE_NOT_FOUND", "Resource not found.", Map.of());
        String body = response.getContentAsString();
        assertFalse(body.contains(marker));
        assertFalse(body.contains(failure.getMessage()));
        assertNull(response.getHeader("WWW-Authenticate"));
    }

    @Test
    void mvcSelectsTypedHandlerAndIncludesOnlyApprovedFields() throws Exception {
        var fields = Map.of("name", "Invalid value");
        var failure = new ApiException(ApiErrorCode.VALIDATION_FAILED, fields);
        failure.initCause(new SQLException("private diagnostic sentinel"));
        assertProblem(mvc(failure), 400, "VALIDATION_FAILED", "One or more fields are invalid.", fields);
    }

    @Test
    void typedNullAndEmptyMapsProduceEmptyObjects() throws Exception {
        assertProblem(mvc(new ApiException(ApiErrorCode.RESOURCE_CONFLICT, null)), 409, "RESOURCE_CONFLICT",
                "The operation conflicts with the current resource state.", Map.of());
        assertProblem(mvc(new ApiException(ApiErrorCode.INTERNAL_SERVER_ERROR)), 500, "SERVER_ERROR",
                "Request failed.", Map.of());
    }

    @Test
    void unexpectedWrapperDoesNotExposeNestedApplicationDetails() throws Exception {
        var nested = new ApiException(ApiErrorCode.INVALID_INPUT, Map.of("name", "private diagnostic sentinel"));
        assertProblem(mvc(new IllegalStateException("internal", nested)), 500, "SERVER_ERROR",
                "Request failed.", Map.of());
    }

    @Test
    void mvcWithoutFilterUsesOneFallbackAndIgnoresClientId() throws Exception {
        String client = UUID.randomUUID().toString();
        var result = MockMvcBuilders.standaloneSetup(new FailureController(new IllegalArgumentException()))
                .setControllerAdvice(errors).build().perform(get("/failure").header(RequestIds.HEADER, client))
                .andReturn();
        assertNotEquals(client, result.getResponse().getHeader(RequestIds.HEADER));
        assertProblem(result.getResponse(), 400, "INVALID_INPUT", "Check your input and try again.", Map.of());
    }

    @Test
    void requestAttributeWinsOverConflictingResponseHeader() throws Exception {
        var request = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();
        new CorrelationIdFilter().doFilter(request, response, (req, res) -> {
            String id = RequestIds.get(request).orElseThrow().toString();
            response.setHeader(RequestIds.HEADER, UUID.randomUUID().toString());
            var body = errors.handle(new IllegalArgumentException(), request, response).getBody();
            assertNotNull(body);
            assertEquals(id, body.requestId());
            assertEquals(List.of(id), response.getHeaders(RequestIds.HEADER));
        });
    }

    @ParameterizedTest
    @CsvSource({"401, UNAUTHORIZED, Invalid credentials or expired access.", "403, FORBIDDEN, Access denied."})
    void securityReusesHeaderAndPreservesChallenge(int status, String code, String message) throws Exception {
        var response = new MockHttpServletResponse();
        String id = UUID.randomUUID().toString();
        response.setHeader(RequestIds.HEADER, id);
        if (status == 401) response.setHeader("WWW-Authenticate", "Bearer");
        errors.write(response, status);
        assertEquals(id, response.getHeader(RequestIds.HEADER));
        assertEquals(status == 401 ? "Bearer" : null, response.getHeader("WWW-Authenticate"));
        assertProblem(response, status, code, message, Map.of());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"invalid", "1-2-3-4-5", "xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx"})
    void securityReplacesMissingOrInvalidId(String header) throws Exception {
        var response = new MockHttpServletResponse();
        if (header != null) response.setHeader(RequestIds.HEADER, header);
        errors.write(response, 403);
        assertNotEquals(header, response.getHeader(RequestIds.HEADER));
        assertProblem(response, 403, "FORBIDDEN", "Access denied.", Map.of());
    }
}
