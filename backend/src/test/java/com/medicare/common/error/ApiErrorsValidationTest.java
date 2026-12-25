package com.medicare.common.error;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import com.medicare.common.request.CorrelationIdFilter;
import com.medicare.common.request.RequestIds;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Valid;
import jakarta.validation.Validation;
import jakarta.validation.constraints.*;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import tools.jackson.databind.ObjectMapper;

class ApiErrorsValidationTest {
    private static final String PRIVATE = "private-diagnostic";
    private static final String INVALID = "Invalid value";
    private final ObjectMapper json = new ObjectMapper();

    record Input(@NotBlank @Size(min = 3, message = PRIVATE) String name,
                 @Positive(message = PRIVATE) int amount) {}

    @RestController
    class Endpoints {
        @PostMapping("/body")
        void body(@Valid @RequestBody Input input) {}

        @PostMapping("/combined")
        void combined(@Valid @RequestBody Input input, @RequestParam("page") @Positive int page) {}

        @GetMapping("/query")
        void query(@RequestParam("size") @Min(value = 1, message = PRIVATE) int size) {}

        @GetMapping("/list")
        void list(@RequestParam("ids") @Size(min = 2) List<Long> ids) {}

        @GetMapping("/path/{id}")
        void path(@PathVariable("id") @Positive long id) {}

        @GetMapping("/enum")
        void choice(@RequestParam("order") java.math.RoundingMode order) {}

        @GetMapping("/result")
        @Positive(message = PRIVATE)
        int result() { return -9; }

        @GetMapping("/internal")
        void internal() {
            try (var factory = Validation.buildDefaultValidatorFactory()) {
                throw new ConstraintViolationException(PRIVATE, factory.getValidator().validate(new Input("", -1)));
            }
        }

        @GetMapping("/database")
        void database() {
            throw new org.hibernate.exception.ConstraintViolationException(PRIVATE,
                    new SQLException("internal SQL"), "internal_constraint");
        }
    }

    // Simulate an executable validator reporting violations directly instead of MVC wrapping them.
    @Validated
    @RestController
    class JakartaEndpoint {
        @GetMapping("/boundary")
        public void boundary(@RequestParam("count") @Positive(message = PRIVATE) int count) throws Exception {
            var method = JakartaEndpoint.class.getMethod("boundary", int.class);
            try (var factory = Validation.buildDefaultValidatorFactory()) {
                var violations = factory.getValidator().forExecutables()
                        .validateParameters(this, method, new Object[]{count});
                throw new ConstraintViolationException(PRIVATE, violations);
            }
        }
    }

    private void check(MockHttpServletRequestBuilder request, Class<? extends Exception> type,
                       int status, Map<String,String> fields) throws Exception {
        String client = UUID.randomUUID().toString();
        var result = MockMvcBuilders.standaloneSetup(new Endpoints(), new JakartaEndpoint())
                .setControllerAdvice(new ApiErrors(json)).addFilters(new CorrelationIdFilter())
                .build().perform(request.header(RequestIds.HEADER, client)).andReturn();
        assertInstanceOf(type, result.getResolvedException());
        var response = result.getResponse();
        assertEquals(status, response.getStatus());
        String id = RequestIds.get(result.getRequest()).orElseThrow().toString();
        assertNotEquals(client, id);
        assertEquals(List.of(id), response.getHeaders(RequestIds.HEADER));
        var actual = json.readValue(response.getContentAsByteArray(), Map.class);
        assertEquals(Map.of("code", status == 400 ? "INVALID_INPUT" : "SERVER_ERROR",
                "message", status == 400 ? "Check your input and try again." : "Request failed.",
                "fieldErrors", fields, "requestId", id), actual);
        assertEquals(fields.keySet().stream().sorted().toList(),
                List.copyOf(((Map<?,?>) actual.get("fieldErrors")).keySet()));
    }

    @Test
    void bodyDeduplicatesAndSortsWithoutRejectedValues() throws Exception {
        check(post("/body").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\" \",\"amount\":-9123}"), MethodArgumentNotValidException.class,
                400, Map.of("amount", INVALID, "name", INVALID));
    }

    @Test
    void methodValidationHandlesBeanAndScalarResultsTogether() throws Exception {
        check(post("/combined").param("page", "-2").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"ok\",\"amount\":1}"), HandlerMethodValidationException.class,
                400, Map.of("name", INVALID, "page", INVALID));
    }

    @Test
    void invalidQuery() throws Exception {
        check(get("/query").param("size", "-5"), HandlerMethodValidationException.class,
                400, Map.of("size", INVALID));
    }

    @Test
    void invalidCollection() throws Exception {
        check(get("/list").param("ids", "7"), HandlerMethodValidationException.class,
                400, Map.of("ids", INVALID));
    }

    @Test
    void invalidPath() throws Exception {
        check(get("/path/-3"), HandlerMethodValidationException.class, 400, Map.of("id", INVALID));
    }

    @Test
    void invalidReturnValueIsServerFailure() throws Exception {
        check(get("/result"), HandlerMethodValidationException.class, 500, Map.of());
    }

    @Test
    void missingParameter() throws Exception {
        check(get("/query"), MissingServletRequestParameterException.class, 400, Map.of("size", INVALID));
    }

    @ParameterizedTest
    @ValueSource(strings = {"size", "order", "id"})
    void invalidConversion(String name) throws Exception {
        var request = switch (name) {
            case "size" -> get("/query").param(name, PRIVATE);
            case "order" -> get("/enum").param(name, PRIVATE);
            default -> get("/path/" + PRIVATE);
        };
        check(request, MethodArgumentTypeMismatchException.class, 400, Map.of(name, INVALID));
    }

    @Test
    void jakartaAtMappedControllerBoundary() throws Exception {
        check(get("/boundary").param("count", "-1"), ConstraintViolationException.class,
                400, Map.of("count", INVALID));
    }

    @Test
    void internalJakartaViolationIsServerFailure() throws Exception {
        check(get("/internal"), ConstraintViolationException.class, 500, Map.of());
    }

    @Test
    void databaseViolationIsServerFailure() throws Exception {
        check(get("/database"), org.hibernate.exception.ConstraintViolationException.class, 500, Map.of());
    }
}
