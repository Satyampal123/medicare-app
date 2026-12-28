package com.medicare.catalog.api;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.medicare.catalog.application.AdminCategoryService;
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

class AdminCategoryControllerTest {
    private static final String PATH = "/api/v1/admin/categories";
    private final ObjectMapper json = new ObjectMapper();
    private final AdminCategoryService service = mock(AdminCategoryService.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new AdminCategoryController(service))
            .setControllerAdvice(new ApiErrors(json)).addFilters(new CorrelationIdFilter()).build();

    @Test
    void defaultsToFirstPageAndIgnoresClientRequestId() throws Exception {
        when(service.list(0, 20, null)).thenReturn(new PageResponse<>(List.of(), 0, 20, 0, 0));
        String client = UUID.randomUUID().toString();
        var response = mvc.perform(get(PATH).header(RequestIds.HEADER, client)).andReturn().getResponse();
        assertEquals(200, response.getStatus());
        String id = response.getHeader(RequestIds.HEADER);
        assertNotEquals(client, id);
        assertEquals(4, UUID.fromString(id).version());
        assertEquals(Map.of("items", List.of(), "page", 0, "size", 20, "totalElements", 0, "totalPages", 0),
                json.readValue(response.getContentAsByteArray(), Map.class));
    }

    @Test
    void acceptsMaximumSizeAndReturnsOnlyAdminFields() throws Exception {
        when(service.list(1, 100, false)).thenReturn(new PageResponse<>(
                List.of(new AdminCategoryDtos.Response(42, "Care", false, 3)), 1, 100, 101, 2));
        var response = mvc.perform(get(PATH + "?active=false&page=1&size=100")).andReturn().getResponse();
        assertEquals(200, response.getStatus());
        assertEquals(Map.of("items", List.of(Map.of("id", 42, "name", "Care", "active", false, "version", 3)), "page", 1,
                "size", 100, "totalElements", 101, "totalPages", 2),
                json.readValue(response.getContentAsByteArray(), Map.class));
    }

    @ParameterizedTest
    @CsvSource({"page,-1", "page,text", "page,''", "page,2147483648", "page,2147483647",
            "size,-1", "size,0", "size,101", "size,text", "size,1.5", "size,''",
            "active,''", "active,yes", "active,1", "active,TRUE", "active,other"})
    void invalidParameterReturnsCorrelatedFieldError(String field, String value) throws Exception {
        var response = mvc.perform(get(PATH).param(field, value)).andReturn().getResponse();
        assertEquals(400, response.getStatus());
        String id = response.getHeader(RequestIds.HEADER);
        assertEquals(4, UUID.fromString(id).version());
        assertEquals(Map.of("code", "INVALID_INPUT", "message", "Check your input and try again.",
                "fieldErrors", Map.of(field, "Invalid value"), "requestId", id),
                json.readValue(response.getContentAsByteArray(), Map.class));
        verifyNoInteractions(service);
    }
}
