package com.medicare.common.error;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import com.medicare.auth.api.AuthController;
import com.medicare.auth.application.AuthService;
import com.medicare.common.request.CorrelationIdFilter;
import com.medicare.common.request.RequestIds;
import jakarta.persistence.OptimisticLockException;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.RollbackException;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.hibernate.StaleObjectStateException;
import org.hibernate.exception.ConstraintViolationException;
import org.hibernate.exception.ConstraintViolationException.ConstraintKind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.orm.jpa.JpaOptimisticLockingFailureException;
import org.springframework.orm.jpa.JpaSystemException;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

class ApiErrorsPersistenceTest {
    private static final String PRIVATE = "private-diagnostic-sentinel";
    private final ObjectMapper json = new ObjectMapper();
    private final ApiErrors errors = new ApiErrors(json);

    @RestController
    class FailureController {
        private final RuntimeException failure;

        FailureController(RuntimeException failure) { this.failure = failure; }

        @GetMapping("/failure")
        public void fail() { throw failure; }
    }

    private void check(Object controller, RequestBuilder request, ApiErrorCode expected) throws Exception {
        var result = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(errors).addFilters(new CorrelationIdFilter())
                .build().perform(request).andReturn();
        var response = result.getResponse();
        String id = RequestIds.get(result.getRequest()).orElseThrow().toString();
        assertEquals(List.of(id), response.getHeaders(RequestIds.HEADER));
        assertEquals(expected.status().value(), response.getStatus());
        assertFalse(response.getContentAsString().contains(PRIVATE));
        assertEquals(Map.of("code", expected.externalCode(), "message", expected.defaultMessage(),
                "fieldErrors", Map.of(), "requestId", id), json.readValue(response.getContentAsByteArray(), Map.class));
    }

    private void check(RuntimeException failure, ApiErrorCode expected) throws Exception {
        check(new FailureController(failure), get("/failure"), expected);
    }

    private static DataIntegrityViolationException duplicate(String key) {
        var driver = new SQLIntegrityConstraintViolationException(PRIVATE, "23000", 1062);
        return new DataIntegrityViolationException(PRIVATE,
                new ConstraintViolationException(PRIVATE, driver, ConstraintKind.UNIQUE, key));
    }

    @Test
    void explicitlyMissingResourceHasEmptyFields() throws Exception {
        check(new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND, Map.of("id", PRIVATE)),
                ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void applicationCanReportConfirmedResourceConflict() throws Exception {
        check(new ApiException(ApiErrorCode.RESOURCE_CONFLICT), ApiErrorCode.RESOURCE_CONFLICT);
    }

    static Stream<RuntimeException> optimisticFailures() {
        var stale = new StaleObjectStateException(PRIVATE, 98765L);
        return Stream.of(new OptimisticLockException(PRIVATE),
                new OptimisticLockingFailureException(PRIVATE),
                new ObjectOptimisticLockingFailureException(PRIVATE, stale),
                new JpaOptimisticLockingFailureException(new OptimisticLockException(PRIVATE)),
                stale, new JpaSystemException(new PersistenceException(new OptimisticLockException(PRIVATE))),
                new TransactionSystemException(PRIVATE, new RollbackException(new OptimisticLockException(PRIVATE))));
    }

    @ParameterizedTest
    @MethodSource("optimisticFailures")
    void translatesOnlyConfirmedOptimisticFailures(RuntimeException failure) throws Exception {
        check(failure, ApiErrorCode.VERSION_CONFLICT);
    }

    private void registration(RuntimeException failure, ApiErrorCode expected) throws Exception {
        var service = mock(AuthService.class);
        when(service.register(any())).thenThrow(failure);
        var request = post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("name", "Sample", "email", "sample@example.test",
                        "password", UUID.randomUUID().toString())));
        check(new AuthController(service), request, expected);
        verify(service).register(any());
    }

    @Test
    void emailRequiresBothVerifiedConstraintAndRegistrationHandler() throws Exception {
        registration(duplicate("users.email"), ApiErrorCode.EMAIL_EXISTS);
        registration(duplicate("unknown"), ApiErrorCode.INTERNAL_SERVER_ERROR);
        check(duplicate("users.email"), ApiErrorCode.INTERNAL_SERVER_ERROR);
    }

    @ParameterizedTest
    @ValueSource(strings = {"categories.uk_categories_name", "medicines.uk_medicines_sku"})
    void knownCatalogUniqueKeysAreResourceConflicts(String key) throws Exception {
        check(duplicate(key), ApiErrorCode.RESOURCE_CONFLICT);
    }

    @ParameterizedTest
    @ValueSource(ints = {1062, 1451, 1452, 3819, 1048})
    void vendorCodeAloneIsInsufficient(int vendorCode) throws Exception {
        var sql = new SQLException(PRIVATE, "23000", vendorCode);
        check(new DataIntegrityViolationException(PRIVATE, sql), ApiErrorCode.INTERNAL_SERVER_ERROR);
        check(new ConstraintViolationException(PRIVATE, sql, "unknown"), ApiErrorCode.INTERNAL_SERVER_ERROR);
    }

    static Stream<RuntimeException> ambiguousFailures() {
        return Stream.of(new EmptyResultDataAccessException(1), new PersistenceException(PRIVATE),
                new DataIntegrityViolationException(PRIVATE), duplicate("unknown"),
                new IllegalStateException(PRIVATE, new OptimisticLockException(PRIVATE)),
                new PersistenceException(new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND)),
                new DataIntegrityViolationException(PRIVATE, new IllegalStateException(duplicate("users.email"))),
                new ConstraintViolationException(PRIVATE, new SQLException(PRIVATE, "23000", 1452),
                        ConstraintKind.UNIQUE, "categories.uk_categories_name"));
    }

    @ParameterizedTest
    @MethodSource("ambiguousFailures")
    void unknownOrUnrelatedCausesStayInternal(RuntimeException failure) throws Exception {
        check(failure, ApiErrorCode.INTERNAL_SERVER_ERROR);
    }

    @Test
    void cyclicPersistenceCausesTerminateSafely() {
        var first = new PersistenceException(PRIVATE);
        var second = new PersistenceException(first);
        first.initCause(second);
        var request = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();
        var result = errors.handle(first, request, response);
        assertEquals(500, result.getStatusCode().value());
        assertEquals(new ApiErrors.Problem("SERVER_ERROR", "Request failed.", Map.of(),
                response.getHeader(RequestIds.HEADER)), result.getBody());
    }
}
