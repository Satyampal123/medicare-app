package com.medicare.inventory.api;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.medicare.common.error.ApiErrors;
import com.medicare.common.request.CorrelationIdFilter;
import com.medicare.inventory.api.AdminInventoryDtos.*;
import com.medicare.inventory.application.AdminInventoryService;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.ObjectMapper;

class AdminInventoryControllerTest {
    private static final String PATH = "/api/v1/admin/medicines/{id}/adjustments";
    private final ObjectMapper json = new ObjectMapper();
    private final AdminInventoryService service = mock(AdminInventoryService.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new AdminInventoryController(service))
            .setControllerAdvice(new ApiErrors(json)).addFilters(new CorrelationIdFilter()).build();

    @ParameterizedTest
    @ValueSource(ints = {101, -5})
    void delegatesSignedDeltaAndNormalizedReason(int delta) throws Exception {
        var request = new Adjustment(4, delta, "Count  A!");
        var movement = new Movement(7, 9, "ADJUSTMENT", delta, 10 + delta, request.reason(), 12, Instant.EPOCH);
        var expected = new Response(movement, movement.balance(), 5);
        when(service.adjust(9, request)).thenReturn(expected);
        var result = mvc.perform(post(PATH, 9).contentType("application/json").content(json.writeValueAsBytes(
                Map.of("version", 4, "delta", delta, "reason", "\u2003Count  A! ")))).andReturn().getResponse();
        assertEquals(201, result.getStatus());
        assertNull(result.getHeader("Location"));
        assertNotNull(result.getHeader("X-Request-ID"));
        assertEquals(json.readTree(json.writeValueAsBytes(expected)), json.readTree(result.getContentAsByteArray()));
        verify(service).adjust(9, request);
    }

    private void reject(String id, String body, String type, int status) throws Exception {
        var result = mvc.perform(post(PATH, id).contentType(type).content(body)).andReturn().getResponse();
        assertEquals(status, result.getStatus());
        var error = json.readTree(result.getContentAsByteArray());
        assertEquals(status == 400 ? "INVALID_INPUT" : "UNSUPPORTED_MEDIA", error.get("code").asString());
        assertEquals(result.getHeader("X-Request-ID"), error.get("requestId").asString());
        verifyNoInteractions(service);
    }

    private void invalid(String body) throws Exception {
        reject("1", body, "application/json", 400);
    }

    private String valid() {
        return "{\"version\":0,\"delta\":1,\"reason\":\"New\"}";
    }

    @ParameterizedTest
    @ValueSource(strings = {"id","medicineId","sku","stock","balance","previousBalance","quantity","direction",
            "kind","actorId","userId","role","orderId","movementId","createdAt","updatedAt","action",
            "targetId","targetType","outcome","requestId","correlationId","unknown"})
    void rejectsProtectedFields(String field) throws Exception {
        invalid("{\"" + field + "\":1," + valid().substring(1));
    }

    @ParameterizedTest
    @ValueSource(strings = {"version","delta","reason"})
    void rejectsMissingNullRepeatedAndWrongTypes(String field) throws Exception {
        var data = new HashMap<String, Object>(Map.of("version", 0, "delta", 1, "reason", "New"));
        data.remove(field);
        invalid(json.writeValueAsString(data));
        invalid("{\"" + field + "\":1," + valid().substring(1));
        for (String value : List.of("null", "true", "[]", "{}", "1.0", "1e2", field.equals("reason") ? "2" : "\"1\"")) {
            invalid("{\"" + field + "\":" + value + "," + json.writeValueAsString(data).substring(1));
        }
    }

    @Test
    void rejectsMalformedAndOutOfBoundsInput() throws Exception {
        for (String input : List.of("", "null", "{}", "{", "[]", "true", valid() + " {}", valid() + " trailing",
                valid().replace("New", " "), valid().replace("New", "\\uD800"), valid().replace("New", "\\uDC00"),
                valid().replace(":0", ":-1"), valid().replace(":0", ":9223372036854775808"),
                valid().replace(":1", ":0"), valid().replace(":1", ":2147483648"),
                valid().replace(":1", ":-2147483649"))) invalid(input);
        for (String id : List.of("0","9223372036854775808")) reject(id, valid(), "application/json", 400);
        reject("1", valid(), "text/plain", 415);
    }

    @Test
    void acceptsFullIntegerRangesAndCountsCodePoints() throws Exception {
        String max = "\ud83d\udc8a".repeat(300);
        for (int delta : List.of(Integer.MAX_VALUE, Integer.MIN_VALUE)) {
            assertEquals(new Adjustment(Long.MAX_VALUE, delta, max), Adjustment.parse(json.writeValueAsBytes(
                    Map.of("version", Long.MAX_VALUE, "delta", delta, "reason", " " + max + " "))));
        }
        invalid(valid().replace("New", max + "x"));
    }
}
