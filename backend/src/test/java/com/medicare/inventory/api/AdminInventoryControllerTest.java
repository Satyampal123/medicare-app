package com.medicare.inventory.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import com.medicare.common.api.PageResponse;
import com.medicare.common.error.ApiErrorCode;
import com.medicare.common.error.ApiException;
import org.junit.jupiter.params.provider.CsvSource;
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

    private static final String HISTORY = "/api/v1/admin/medicines/{id}/movements";

    @Test
    void historyDefaultsIgnoreUnsupportedFiltersAndSort() throws Exception {
        var item = new Movement(7, 4, "ADJUSTMENT", -1, 0, "Count", 12, Instant.EPOCH);
        var expected = new PageResponse<>(List.of(item), 0, 20, 1, 1);
        when(service.history(4, 0, 20)).thenReturn(expected);
        var result = mvc.perform(get(HISTORY, "004").param("sort", "id,asc").param("kind", "other")
                .header("X-Request-ID", "untrusted")).andReturn().getResponse();
        assertEquals(200, result.getStatus());
        assertEquals(4, UUID.fromString(result.getHeader("X-Request-ID")).version());
        var body = json.readTree(result.getContentAsByteArray());
        assertEquals(Set.of("items", "page", "size", "totalElements", "totalPages"), body.propertyNames());
        assertEquals(Set.of("id", "medicineId", "kind", "delta", "balance", "reason", "actorId", "createdAt"),
                body.at("/items/0").propertyNames());
        assertEquals(json.readTree(json.writeValueAsBytes(expected)), body);
        verify(service).history(4, 0, 20);
    }

    @ParameterizedTest
    @CsvSource({"000,001", "3,3", "107374182,20", "21474836,100", "2147483647,1"})
    void emptyPagesKeepRequestedMetadata(String page, String size) throws Exception {
        int index = Integer.parseInt(page);
        int limit = Integer.parseInt(size);
        var expected = new PageResponse<Movement>(List.of(), index, limit, index == 3 ? 7 : 0, index == 3 ? 3 : 0);
        when(service.history(Long.MAX_VALUE, index, limit)).thenReturn(expected);
        var result = mvc.perform(get(HISTORY, Long.MAX_VALUE).param("page", page).param("size", size))
                .andReturn().getResponse();
        assertEquals(200, result.getStatus());
        assertEquals(json.readTree(json.writeValueAsBytes(expected)), json.readTree(result.getContentAsByteArray()));
        verify(service).history(Long.MAX_VALUE, index, limit);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "000", "9223372036854775808", "99999999999999999999999999999"})
    void invalidHistoryId(String id) throws Exception {
        var result = mvc.perform(get(HISTORY, id)).andReturn().getResponse();
        assertEquals(400, result.getStatus());
        assertEquals("INVALID_INPUT", json.readTree(result.getContentAsByteArray()).get("code").asString());
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @CsvSource({"page,-1,", "page,'',", "page,' ',", "page,' 1 ',", "page,1.5,", "page,x,", "page,１２,", "page,+1,",
            "page,2147483648,", "page,107374183,", "page,21474837,100", "page,2147483647,2",
            "size,-1,", "size,0,", "size,101,", "size,'',", "size,' ',", "size,1.5,", "size,+1,", "size,2147483648,",
            "size,x,", "size,１２,", "size,1,1", "size,1,2", "page,0,0", "page,0,1"})
    void invalidHistoryQuery(String field, String value, String extra) throws Exception {
        var request = get(HISTORY, 4).param(field, value);
        if (extra != null) request.param(field.equals("page") && !value.equals("0") ? "size" : field, extra);
        var result = mvc.perform(request).andReturn().getResponse();
        assertEquals(400, result.getStatus());
        var body = json.readTree(result.getContentAsByteArray());
        assertEquals("INVALID_INPUT", body.get("code").asString());
        assertTrue(body.get("fieldErrors").has(field));
        assertEquals(result.getHeader("X-Request-ID"), body.get("requestId").asString());
        verifyNoInteractions(service);
    }

    @Test
    void historyErrorsAreSanitized() throws Exception {
        when(service.history(4, 0, 20)).thenThrow(new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND))
                .thenThrow(new IllegalStateException("internal diagnostic"));
        for (int status : List.of(404, 500)) {
            var result = mvc.perform(get(HISTORY, 4)).andReturn().getResponse();
            assertEquals(status, result.getStatus());
            assertFalse(result.getContentAsString().contains("internal diagnostic"));
            assertEquals(status == 404 ? "RESOURCE_NOT_FOUND" : "SERVER_ERROR",
                    json.readTree(result.getContentAsByteArray()).get("code").asString());
        }
    }
}
