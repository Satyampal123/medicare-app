package com.medicare.catalog.api;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.medicare.catalog.application.MedicineQueryService;
import com.medicare.common.api.PageResponse;
import com.medicare.common.error.ApiErrorCode;
import com.medicare.common.error.ApiErrors;
import com.medicare.common.error.ApiException;
import com.medicare.common.request.CorrelationIdFilter;
import com.medicare.common.request.RequestIds;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.ObjectMapper;

class MedicineControllerTest {
    private static final String PATH = "/api/v1/medicines";
    private final ObjectMapper json = new ObjectMapper();
    private final MedicineQueryService service = mock(MedicineQueryService.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new MedicineController(service))
            .setControllerAdvice(new ApiErrors(json)).addFilters(new CorrelationIdFilter()).build();

    @Test
    void detailHasOnlyApprovedFieldsAndServerId() throws Exception {
        when(service.detail(42)).thenReturn(new MedicineDtos.Detail(42, 2, "ABC", "Sample", "Maker",
                "Box", "Full description", null, "20.00", true, false));
        String client = UUID.randomUUID().toString();
        var response = mvc.perform(get(PATH + "/42").header(RequestIds.HEADER, client)).andReturn().getResponse();
        assertEquals(200, response.getStatus());
        String id = response.getHeader(RequestIds.HEADER);
        assertNotEquals(client, id);
        assertEquals(4, UUID.fromString(id).version());
        assertEquals(json.readTree("""
                {"id":42,"categoryId":2,"sku":"ABC","name":"Sample","manufacturer":"Maker",
                 "pack":"Box","description":"Full description","imageUrl":null,"price":"20.00",
                 "inStock":true,"requiresPrescription":false}
                """), json.readTree(response.getContentAsByteArray()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "9223372036854775808"})
    void invalidDetailIdIsRejectedBeforeLookup(String value) throws Exception {
        var response = mvc.perform(get(PATH + "/" + value)).andReturn().getResponse();
        assertEquals(400, response.getStatus());
        assertEquals(Map.of("code", "INVALID_INPUT", "message", "Check your input and try again.",
                "fieldErrors", Map.of("id", "Invalid value"), "requestId", response.getHeader(RequestIds.HEADER)),
                json.readValue(response.getContentAsByteArray(), Map.class));
        verifyNoInteractions(service);
    }

    @Test
    void missingDetailReturnsSafeNotFound() throws Exception {
        when(service.detail(42)).thenThrow(new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND));
        var response = mvc.perform(get(PATH + "/42")).andReturn().getResponse();
        assertEquals(404, response.getStatus());
        assertEquals(Map.of("code", "RESOURCE_NOT_FOUND", "message", "Resource not found.",
                "fieldErrors", Map.of(), "requestId", response.getHeader(RequestIds.HEADER)),
                json.readValue(response.getContentAsByteArray(), Map.class));
    }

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
    void stripsSearchWhitespaceAndPassesNullCategory() throws Exception {
        when(service.list(1, 5, "Tablet", null)).thenReturn(new PageResponse<>(List.of(), 1, 5, 0, 0));
        var response = mvc.perform(get(PATH + "?page=1&size=5").param("q", "\u2003Tablet  "))
                .andReturn().getResponse();
        assertEquals(200, response.getStatus());
        verify(service).list(1, 5, "Tablet", null);
    }

    @Test
    void passesCategoryWithNullSearchAndDefaultPagination() throws Exception {
        when(service.list(0, 20, null, 7L)).thenReturn(new PageResponse<>(List.of(), 0, 20, 0, 0));
        var response = mvc.perform(get(PATH + "?categoryId=7")).andReturn().getResponse();
        assertEquals(200, response.getStatus());
        verify(service).list(0, 20, null, 7L);
    }

    @Test
    void stripsSearchWhitespaceAndPassesBothFilters() throws Exception {
        when(service.list(1, 5, "Tablet", 7L)).thenReturn(new PageResponse<>(List.of(), 1, 5, 0, 0));
        var response = mvc.perform(get(PATH + "?categoryId=7&page=1&size=5").param("q", "  Tablet  "))
                .andReturn().getResponse();
        assertEquals(200, response.getStatus());
        verify(service).list(1, 5, "Tablet", 7L);
    }

    @ParameterizedTest
    @CsvSource({"page,-1", "page,abc", "page,''", "page,2147483648", "page,2147483647",
            "size,0", "size,-1", "size,101", "size,abc", "size,1.5", "size,''", "size,4294967296",
            "q,''", "q,'   '", "categoryId,''", "categoryId,0", "categoryId,-1", "categoryId,abc",
            "categoryId,1.5", "categoryId,9223372036854775808"})
    void rejectsInvalidFields(String field, String value) throws Exception {
        String client = UUID.randomUUID().toString();
        var response = mvc.perform(get(PATH).param(field, value).header(RequestIds.HEADER, client))
                .andReturn().getResponse();
        assertEquals(400, response.getStatus());
        String id = response.getHeader(RequestIds.HEADER);
        assertNotEquals(client, id);
        assertEquals(4, UUID.fromString(id).version());
        assertEquals(Map.of("code", "INVALID_INPUT", "message", "Check your input and try again.",
                "fieldErrors", Map.of(field, "Invalid value"), "requestId", id),
                json.readValue(response.getContentAsByteArray(), Map.class));
        verifyNoInteractions(service);
    }
}
