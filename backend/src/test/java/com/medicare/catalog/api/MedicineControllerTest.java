package com.medicare.catalog.api;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.medicare.catalog.application.MedicineQueryService;
import com.medicare.common.api.PageResponse;
import com.medicare.common.error.ApiErrors;
import com.medicare.common.request.CorrelationIdFilter;
import com.medicare.common.request.RequestIds;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.ObjectMapper;
import com.medicare.catalog.api.MedicineDtos.Detail;
import com.medicare.common.error.ApiErrorCode;
import com.medicare.common.error.ApiException;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;

class MedicineControllerTest {
    private static final String PATH = "/api/v1/medicines";
    private final ObjectMapper json = new ObjectMapper();
    private final MedicineQueryService service = mock(MedicineQueryService.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new MedicineController(service))
            .setControllerAdvice(new ApiErrors(json)).addFilters(new CorrelationIdFilter()).build();

    @Test
    void emptyDefaultPage() throws Exception {
        when(service.list(0, 20, null, null)).thenReturn(new PageResponse<>(List.of(), 0, 20, 0, 0));
        var response = mvc.perform(get(PATH)).andReturn().getResponse();
        assertEquals(200, response.getStatus());
        assertEquals(Map.of("items", List.of(), "page", 0, "size", 20, "totalElements", 0, "totalPages", 0),
                json.readValue(response.getContentAsByteArray(), Map.class));
    }

    @Test
    void acceptsMaximumSizeAndReturnsExactlyThePublicCard() throws Exception {
        var item = new MedicineDtos.Summary(1, 2, "ABC", "Sample", "Maker", "Box", null, "20.00", true, false);
        when(service.list(0, 100, null, null)).thenReturn(new PageResponse<>(List.of(item), 0, 100, 1, 1));
        var response = mvc.perform(get(PATH + "?size=100")).andReturn().getResponse();
        assertEquals(200, response.getStatus());
        assertEquals(json.readTree("""
                {"items":[{"id":1,"categoryId":2,"sku":"ABC","name":"Sample","manufacturer":"Maker",
                "pack":"Box","imageUrl":null,"price":"20.00","inStock":true,"requiresPrescription":false}],
                "page":0,"size":100,"totalElements":1,"totalPages":1}
                """), json.readTree(response.getContentAsByteArray()));
    }
    @Test
    void acceptsMedicineSearch() throws Exception {

        when(service.list(0, 20, "dolo", null))
                .thenReturn(new PageResponse<>(
                        List.of(), 0, 20, 0, 0
                ));

        var response = mvc.perform(
                get(PATH).param("q", "dolo")
        ).andReturn().getResponse();

        assertEquals(200, response.getStatus());

        verify(service).list(0, 20, "dolo", null);
    }
    @Test
    void acceptsCategoryFilter() throws Exception {

        when(service.list(0, 20, null, 2L))
                .thenReturn(new PageResponse<>(
                        List.of(), 0, 20, 0, 0
                ));

        var response = mvc.perform(
                get(PATH).param("categoryId", "2")
        ).andReturn().getResponse();

        assertEquals(200, response.getStatus());

        verify(service).list(0, 20, null, 2L);
    }
    @Test
    void acceptsCombinedFilters() throws Exception {

        when(service.list(0, 20, "dolo", 2L))
                .thenReturn(new PageResponse<>(
                        List.of(), 0, 20, 0, 0
                ));

        var response = mvc.perform(
                get(PATH)
                        .param("q", "dolo")
                        .param("categoryId", "2")
        ).andReturn().getResponse();

        assertEquals(200, response.getStatus());

        verify(service).list(0, 20, "dolo", 2L);
    }

    @ParameterizedTest
    @CsvSource({
            "page,-1",
            "page,abc",
            "page,''",
            "page,2147483648",
            "page,2147483647",
            "size,0",
            "size,-1",
            "size,101",
            "size,abc",
            "size,1.5",
            "size,''",
            "size,4294967296",
            "q,''",
            "categoryId,''"
    })
    void rejectsInvalidFields(String field, String value) throws Exception {

        String client = UUID.randomUUID().toString();

        var response = mvc.perform(
                get(PATH)
                        .param(field, value)
                        .header(RequestIds.HEADER, client)
        ).andReturn().getResponse();

        assertEquals(400, response.getStatus());

        String id = response.getHeader(RequestIds.HEADER);

        assertNotEquals(client, id);
        assertEquals(4, UUID.fromString(id).version());

        String reason;

        if (field.equals("q")) {
            reason = "Must contain 1 to 100 characters";
        } else if (field.equals("categoryId")) {
            reason = "Must be a positive integer";
        } else {
            reason = "Invalid value";
        }

        assertEquals(
                Map.of(
                        "code", "INVALID_INPUT",
                        "message", "Check your input and try again.",
                        "fieldErrors", Map.of(field, reason),
                        "requestId", id
                ),
                json.readValue(
                        response.getContentAsByteArray(),
                        Map.class
                )
        );

        verifyNoInteractions(service);
    }
    @Test
    void returnsMedicineDetailById() throws Exception {

        var medicine = new Detail(
                10L,
                2L,
                "MED-001",
                "Sample Medicine",
                "Maker",
                "15 tablets",
                "Sample description",
                null,
                "35.00",
                true,
                false
        );

        when(service.getById(10L)).thenReturn(medicine);

        var response = mvc.perform(get(PATH + "/10"))
                .andReturn()
                .getResponse();

        assertEquals(200, response.getStatus());

        var actual = json.readTree(
                response.getContentAsByteArray()
        );

        assertEquals(10L, actual.get("id").asLong());
        assertEquals(2L, actual.get("categoryId").asLong());
        assertEquals("MED-001", actual.get("sku").asText());
        assertEquals("Sample Medicine", actual.get("name").asText());
        assertEquals("Maker", actual.get("manufacturer").asText());
        assertEquals("15 tablets", actual.get("pack").asText());
        assertEquals("Sample description", actual.get("description").asText());

        assertTrue(actual.get("imageUrl").isNull());

        assertEquals("35.00", actual.get("price").asText());
        assertTrue(actual.get("inStock").asBoolean());
        assertFalse(actual.get("requiresPrescription").asBoolean());

        verify(service).getById(10L);
    }
    @ParameterizedTest
    @CsvSource({
            "abc",
            "0",
            "-1",
            "1.5",
            "9223372036854775808"
    })
    void rejectsInvalidMedicineId(String id) throws Exception {

        var response = mvc.perform(
                get(PATH + "/" + id)
        ).andReturn().getResponse();

        assertEquals(400, response.getStatus());

        verifyNoInteractions(service);
    }
    @Test
    void returns404WhenMedicineNotFound() throws Exception {

        when(service.getById(99L))
                .thenThrow(new ApiException(
                        ApiErrorCode.RESOURCE_NOT_FOUND
                ));

        var response = mvc.perform(get(PATH + "/99"))
                .andReturn()
                .getResponse();

        assertEquals(404, response.getStatus());

        verify(service).getById(99L);
    }
}
