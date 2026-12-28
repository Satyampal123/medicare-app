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
}
