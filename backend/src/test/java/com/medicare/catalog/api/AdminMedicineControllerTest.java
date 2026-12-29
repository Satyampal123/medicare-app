package com.medicare.catalog.api;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.medicare.catalog.application.AdminMedicineService;
import com.medicare.common.api.PageResponse;
import com.medicare.common.error.ApiErrors;
import com.medicare.common.request.CorrelationIdFilter;
import com.medicare.common.request.RequestIds;
import java.util.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.ObjectMapper;

class AdminMedicineControllerTest {
    private static final String PATH = "/api/v1/admin/medicines";
    private final ObjectMapper json = new ObjectMapper();
    private final AdminMedicineService service = mock(AdminMedicineService.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new AdminMedicineController(service))
            .setControllerAdvice(new ApiErrors(json)).addFilters(new CorrelationIdFilter()).build();

    @Test
    void defaultsIgnoreUnknownFiltersAndReturnOnlyAdminFields() throws Exception {
        var item = new AdminMedicineDtos.Response(3, 2, "Care", "ABC", "Tablet", "Maker", "Box",
                "Full description", null, "45.50", 9, true, false, 7);
        when(service.list(0, 20, null, null, null, null))
                .thenReturn(new PageResponse<>(List.of(item), 0, 20, 1, 1));
        String client = UUID.randomUUID().toString();
        var response = mvc.perform(get(PATH + "?sort=stock&sku=XYZ&inStock=false")
                .header(RequestIds.HEADER, client)).andReturn().getResponse();
        assertEquals(200, response.getStatus());
        String id = response.getHeader(RequestIds.HEADER);
        assertNotEquals(client, id);
        assertEquals(4, UUID.fromString(id).version());
        assertEquals(json.readTree("""
                {"items":[{"id":3,"categoryId":2,"categoryName":"Care","sku":"ABC","name":"Tablet",
                "manufacturer":"Maker","pack":"Box","description":"Full description","imageUrl":null,
                "price":"45.50","stock":9,"requiresPrescription":true,"active":false,"version":7}],
                "page":0,"size":20,"totalElements":1,"totalPages":1}
                """), json.readTree(response.getContentAsByteArray()));
    }

    @Test
    void combinesFiltersWithoutChangingInternalWhitespaceOrWildcards() throws Exception {
        when(service.list(3, 100, "A  B%_", Long.MAX_VALUE, false, true))
                .thenReturn(new PageResponse<>(List.of(), 3, 100, 0, 0));
        var response = mvc.perform(get(PATH + "?page=3&size=100&active=false&lowStock=true")
                .param("categoryId", Long.toString(Long.MAX_VALUE)).param("q", "  A  B%_  "))
                .andReturn().getResponse();
        assertEquals(200, response.getStatus());
        assertEquals(json.readTree("""
                {"items":[],"page":3,"size":100,"totalElements":0,"totalPages":0}
                """), json.readTree(response.getContentAsByteArray()));
    }

    @ParameterizedTest
    @CsvSource({"q,''", "q,'   '", "categoryId,0", "categoryId,-1", "categoryId,x", "categoryId,1.5",
            "categoryId,''", "categoryId,9223372036854775808", "categoryId,+1",
            "active,TRUE", "active,FALSE", "active,1", "active,0", "active,yes", "active,no", "active,''",
            "lowStock,TRUE", "lowStock,FALSE", "lowStock,1", "lowStock,0", "lowStock,yes", "lowStock,no",
            "lowStock,''", "lowStock,' false '", "page,-1", "page,''", "page,1.5", "page,x",
            "page,2147483648", "page,107374183", "size,0", "size,101", "size,-1", "size,''",
            "size,1.5", "size,x", "size,2147483648"})
    void rejectsInvalidInput(String field, String value) throws Exception {
        var response = mvc.perform(get(PATH).param(field, value)).andReturn().getResponse();
        assertEquals(400, response.getStatus());
        assertEquals(Map.of("code", "INVALID_INPUT", "message", "Check your input and try again.",
                "fieldErrors", Map.of(field, "Invalid value"), "requestId", response.getHeader(RequestIds.HEADER)),
                json.readValue(response.getContentAsByteArray(), Map.class));
        verifyNoInteractions(service);
    }

    private Map<String, Object> request() {
        return new TreeMap<>(Map.of("categoryId", 7, "sku", " A-B ", "name", "\u2003Test  Name ",
                "manufacturer", " Maker ", "pack", " Box ", "description", " First\nSecond ",
                "price", "25.5", "requiresPrescription", false));
    }

    private void reject(String body, String type, int status, String... fields) throws Exception {
        var result = mvc.perform(post(PATH).contentType(type).content(body)).andReturn().getResponse();
        assertEquals(status, result.getStatus());
        var problem = json.readTree(result.getContentAsByteArray());
        assertEquals(status == 400 ? "INVALID_INPUT" : "UNSUPPORTED_MEDIA", problem.get("code").asString());
        assertEquals(result.getHeader(RequestIds.HEADER), problem.get("requestId").asString());
        if (fields.length > 0) {
            var errors = problem.get("fieldErrors");
            assertEquals(Set.of(fields), errors.propertyNames());
            for (String field : fields) assertEquals("Invalid value", errors.get(field).asString());
        }
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void createsNormalizedMedicine(boolean prescription) throws Exception {
        var fields = request();
        fields.put("requiresPrescription", prescription);
        var expected = new AdminMedicineDtos.Create(7, "A-B", "Test  Name", "Maker", "Box", "First\nSecond", "25.5", prescription);
        var created = new AdminMedicineDtos.Response(9, 7, "Care", "A-B", "Test  Name", "Maker", "Box",
                "First\nSecond", null, "25.50", 0, prescription, true, 0);
        when(service.create(expected)).thenReturn(created);
        var result = mvc.perform(post(PATH).contentType("application/json").content(json.writeValueAsBytes(fields)))
                .andReturn().getResponse();
        assertEquals(201, result.getStatus());
        assertEquals("/api/v1/medicines/9", result.getHeader("Location"));
        assertEquals(json.readTree(json.writeValueAsBytes(created)), json.readTree(result.getContentAsByteArray()));
        verify(service).create(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"categoryId", "sku", "name", "manufacturer", "pack", "description", "price", "requiresPrescription"})
    void requiredAndStrict(String field) throws Exception {
        var data = request();
        data.remove(field);
        reject(json.writeValueAsString(data), "application/json", 400, field);
        data.put(field, null);
        reject(json.writeValueAsString(data), "application/json", 400, field);
        for (Object value : List.of(List.of(), Map.of(), "  ", 0, 1.5)) {
            data.put(field, value);
            reject(json.writeValueAsString(data), "application/json", 400, field);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"id","stock","active","imageKey","imageUrl","version","categoryName","createdAt",
            "updatedAt","actorId","requestId","role","extra"})
    void rejectsInjectedProperties(String key) throws Exception {
        var data = request();
        data.put(key, key.equals("active") ? true : 0);
        reject(json.writeValueAsString(data), "application/json", 400);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "0.00", "-1", "+1", "25.555", "25.500", "025.50", "10000000000.00",
            "1e3", "25,50", " 25.50 ", ".5", "25.", "1\n"})
    void rejectsInvalidPrices(String price) throws Exception {
        var data = request();
        data.put("price", price);
        reject(json.writeValueAsString(data), "application/json", 400, "price");
    }

    @Test
    void rejectsMalformedAmbiguousOrCoercedInput() throws Exception {
        String body = json.writeValueAsString(request());
        for (String bad : List.of("", "{}", "{", "null", "[]", "true", body + " {}", body + " junk",
                "{\"sku\":\"other\"," + body.substring(1), body.replace("Maker", "\\uD800"),
                body.replace("First", "\\uDC00"), body.replace("false", "\"true\""),
                body.replace(":7", ":9223372036854775808"), body.replace(":7", ":-1"),
                body.replace(":7", ":7.0"), body.replace(":7", ":\"7\""),
                body.replace("false", "\"false\""), body.replace("false", "1"), body.replace("\"25.5\"", "25.5"))) {
            reject(bad, "application/json", 400);
        }
        reject(body.replace("Maker", " ").replace("25.5", "0"), "application/json", 400, "manufacturer", "price");
        for (String type : List.of("text/plain", "multipart/form-data")) reject(body, type, 415);
    }

    @ParameterizedTest
    @CsvSource({"sku,64", "name,160", "manufacturer,160", "pack,100", "description,65535"})
    void enforcesNormalizedLimits(String field, int limit) throws Exception {
        var data = request();
        String max = field.equals("description") ? "\u20ac".repeat(limit / 3) : "\ud83d\udc8a".repeat(limit);
        data.put(field, max + "x");
        reject(json.writeValueAsString(data), "application/json", 400, field);
        data.put(field, " " + max + " ");
        assertDoesNotThrow(() -> AdminMedicineDtos.Create.parse(json.writeValueAsBytes(data)));
    }

    private void badPatch(String id, String body, String type, int expected) throws Exception {
        var result = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .patch(PATH + "/" + id).contentType(type).content(body)).andReturn().getResponse();
        assertEquals(expected, result.getStatus());
        assertEquals(result.getHeader("X-Request-ID"), json.readTree(result.getContentAsString()).get("requestId").asString());
        verifyNoInteractions(service);
    }

    @Test
    void patchDelegatesOnlyPresentFields() throws Exception {
        var result = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .patch(PATH + "/7").contentType("application/json")
                .content("{\"version\":0,\"name\":\"\\u2003A  B! \",\"active\":false}")).andReturn();
        assertEquals(200, result.getResponse().getStatus());
        verify(service).update(7, new AdminMedicineDtos.Update(0, null, "A  B!", null, null, null, null, null, false));
    }

    @ParameterizedTest
    @ValueSource(strings = {"id","sku","stock","imageKey","imageUrl","categoryName","createdAt","updatedAt",
            "actorId","role","action","targetId","targetType","outcome","requestId","correlationId","unknown"})
    void rejectsProtectedProperties(String field) throws Exception {
        badPatch("7", json.writeValueAsString(Map.of("version", 0, "active", true, field, 7)), "application/json", 400);
    }

    @Test
    void rejectsAmbiguityCoercionAndOverflow() throws Exception {
        for (String invalid : List.of("", "{", "null", "[]", "true", "{}", "{\"version\":0}", "{\"active\":false}",
                "{\"version\":0,\"active\":false,\"active\":true}", "{\"version\":0,\"active\":false} {}",
                "{\"version\":0,\"name\":\"\\uD800\"}")) badPatch("7", invalid, "application/json", 400);
        for (String field : List.of("version","categoryId","name","manufacturer","description","pack","price",
                "active","requiresPrescription")) {
            for (String raw : List.of("null","[]","{}", "\" \"", "1.5", "1e1", "-1","9223372036854775808")) {
                String other = field.equals("version") ? "\"active\":true" : "\"version\":0";
                badPatch("7", "{" + other + ",\"" + field + "\":" + raw + "}", "application/json", 400);
            }
        }
        for (String entry : List.of("\"categoryId\":0","\"categoryId\":\"1\"","\"price\":25",
                "\"active\":\"false\"","\"requiresPrescription\":0","\"name\":true")) {
            badPatch("7", "{\"version\":0," + entry + "}", "application/json", 400);
        }
        String valid = "{\"version\":0,\"active\":false}";
        for (String id : List.of("0","9223372036854775808")) badPatch(id, valid, "application/json", 400);
        badPatch("7", valid, "text/plain", 415);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0","025.50","25.500","+25","-25","1e3"," 25.50 ","10000000000","1\n"})
    void rejectsBadPatchPrice(String price) throws Exception {
        badPatch("7", json.writeValueAsString(Map.of("version", 0, "price", price)), "application/json", 400);
    }

    @ParameterizedTest
    @CsvSource({"name,160","manufacturer,160","pack,100","description,65535"})
    void patchUnicodeLimits(String field, int limit) throws Exception {
        String max = field.equals("description") ? "\u20ac".repeat(limit / 3) : "\ud83d\udc8a".repeat(limit);
        assertDoesNotThrow(() -> AdminMedicineDtos.Update.parse(json.writeValueAsBytes(
                Map.of("version", Long.MAX_VALUE, "categoryId", Long.MAX_VALUE, field, " " + max + " "))));
        badPatch("7", json.writeValueAsString(Map.of("version", 0, field, max + "x")), "application/json", 400);
    }

    @Test
    void combinedPatchReturnsExactAdministrativeRecord() throws Exception {
        var expected = new AdminMedicineDtos.Response(7, 3, "Care", "SKU", "New", "Maker", "Pack",
                "Desc", null, "0.01", 15, false, false, 5);
        var input = new AdminMedicineDtos.Update(4, 3L, "New", null, null, null, "0.01", false, false);
        when(service.update(7, input)).thenReturn(expected);
        var result = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .patch(PATH + "/7").contentType("application/json").content(json.writeValueAsBytes(
                        Map.of("version", 4, "categoryId", 3, "name", " New ", "price", "0.01",
                                "active", false, "requiresPrescription", false)))).andReturn().getResponse();
        assertEquals(200, result.getStatus());
        assertEquals(json.readTree(json.writeValueAsBytes(expected)), json.readTree(result.getContentAsByteArray()));
        verify(service).update(7, input);
    }
}
