
package com.medicare.cart.api;

import com.medicare.cart.application.CartService;
import com.medicare.common.error.ApiErrorCode;
import com.medicare.common.error.ApiErrors;
import com.medicare.common.error.ApiException;
import com.medicare.common.request.CorrelationIdFilter;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

class CartControllerTest {

    private static final String PATH = "/api/v1/cart";

    private final ObjectMapper json = new ObjectMapper();

    private final CartService service =
            mock(CartService.class);

    private final MockMvc mvc = MockMvcBuilders
            .standaloneSetup(new CartController(service))
            .setControllerAdvice(new ApiErrors(json))
            .addFilters(new CorrelationIdFilter())
            .build();

    private CartDtos.Quote emptyQuote(long version) {
        return new CartDtos.Quote(
                version,
                List.of(),
                "0.00",
                false,
                false,
                List.of());
    }

    // GET CART

    @Test
    void returnsCurrentCart() throws Exception {

        when(service.get(any()))
                .thenReturn(emptyQuote(0));

        var response = mvc.perform(get(PATH))
                .andReturn().getResponse();

        assertEquals(200, response.getStatus());

        var body = json.readTree(
                response.getContentAsByteArray());

        assertEquals(0, body.get("cartVersion").asInt());
        assertEquals("0.00", body.get("total").asText());
        assertEquals(false, body.get("canCheckout").asBoolean());
        assertEquals(0, body.get("lines").size());

        verify(service).get(any());
    }

    // INVALID MEDICINE IDS

    @ParameterizedTest
    @ValueSource(strings = {
            "0", "-1", "abc", "1.5", "+1",
            "9223372036854775808"
    })
    void rejectsInvalidPutMedicineId(String id)
            throws Exception {

        var response = mvc.perform(
                        put(PATH + "/items/{medicineId}", id)
                                .contentType("application/json")
                                .content("""
                                        {
                                          "quantity": 1,
                                          "cartVersion": 0
                                        }
                                        """))
                .andReturn().getResponse();

        assertEquals(400, response.getStatus());

        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "0", "-1", "abc", "1.5", "+1",
            "9223372036854775808"
    })
    void rejectsInvalidDeleteMedicineId(String id)
            throws Exception {

        var response = mvc.perform(
                        delete(PATH + "/items/{medicineId}", id)
                                .param("cartVersion", "0"))
                .andReturn().getResponse();

        assertEquals(400, response.getStatus());

        verifyNoInteractions(service);
    }

    // QUANTITY VALIDATION

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 100})
    void rejectsInvalidQuantity(int quantity)
            throws Exception {

        String request = """
                {
                  "quantity": %d,
                  "cartVersion": 0
                }
                """.formatted(quantity);

        var response = mvc.perform(
                        put(PATH + "/items/4")
                                .contentType("application/json")
                                .content(request))
                .andReturn().getResponse();

        assertEquals(400, response.getStatus());

        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 99})
    void acceptsQuantityBoundaries(int quantity)
            throws Exception {

        when(service.put(any(), eq(4L), any()))
                .thenReturn(emptyQuote(1));

        String request = """
                {
                  "quantity": %d,
                  "cartVersion": 0
                }
                """.formatted(quantity);

        var response = mvc.perform(
                        put(PATH + "/items/4")
                                .contentType("application/json")
                                .content(request))
                .andReturn().getResponse();

        assertEquals(200, response.getStatus());

        verify(service).put(
                any(),
                eq(4L),
                eq(new CartDtos.ChangeItem(quantity, 0L)));
    }

    @Test
    void rejectsMissingQuantity() throws Exception {

        var response = mvc.perform(
                        put(PATH + "/items/4")
                                .contentType("application/json")
                                .content("""
                                        {"cartVersion": 0}
                                        """))
                .andReturn().getResponse();

        assertEquals(400, response.getStatus());

        verifyNoInteractions(service);
    }

    // PUT VERSION VALIDATION

    @Test
    void rejectsMissingPutVersion() throws Exception {

        var response = mvc.perform(
                        put(PATH + "/items/4")
                                .contentType("application/json")
                                .content("""
                                        {"quantity": 2}
                                        """))
                .andReturn().getResponse();

        assertEquals(400, response.getStatus());

        verifyNoInteractions(service);
    }

    @Test
    void rejectsNegativePutVersion() throws Exception {

        var response = mvc.perform(
                        put(PATH + "/items/4")
                                .contentType("application/json")
                                .content("""
                                        {
                                          "quantity": 2,
                                          "cartVersion": -1
                                        }
                                        """))
                .andReturn().getResponse();

        assertEquals(400, response.getStatus());

        verifyNoInteractions(service);
    }

    // DELETE VERSION VALIDATION

    @Test
    void rejectsMissingDeleteVersion() throws Exception {

        var response = mvc.perform(
                        delete(PATH + "/items/4"))
                .andReturn().getResponse();

        assertEquals(400, response.getStatus());

        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "-1", "abc", "1.5",
            "9223372036854775808"
    })
    void rejectsInvalidDeleteVersion(String version)
            throws Exception {

        var response = mvc.perform(
                        delete(PATH + "/items/4")
                                .param("cartVersion", version))
                .andReturn().getResponse();

        assertEquals(400, response.getStatus());

        verifyNoInteractions(service);
    }

    // SUCCESSFUL PUT

    @Test
    void forwardsVersionedPutRequest() throws Exception {

        when(service.put(any(), eq(4L), any()))
                .thenReturn(emptyQuote(1));

        var response = mvc.perform(
                        put(PATH + "/items/4")
                                .contentType("application/json")
                                .content("""
                                        {
                                          "quantity": 2,
                                          "cartVersion": 0
                                        }
                                        """))
                .andReturn().getResponse();

        assertEquals(200, response.getStatus());

        assertEquals(
                1,
                json.readTree(response.getContentAsByteArray())
                        .get("cartVersion").asInt());

        verify(service).put(
                any(),
                eq(4L),
                eq(new CartDtos.ChangeItem(2, 0L)));
    }

    // SUCCESSFUL DELETE

    @Test
    void forwardsVersionedDeleteRequest() throws Exception {

        when(service.delete(any(), eq(4L), eq(1L)))
                .thenReturn(emptyQuote(2));

        var response = mvc.perform(
                        delete(PATH + "/items/4")
                                .param("cartVersion", "1"))
                .andReturn().getResponse();

        assertEquals(200, response.getStatus());

        assertEquals(
                2,
                json.readTree(response.getContentAsByteArray())
                        .get("cartVersion").asInt());

        verify(service).delete(any(), eq(4L), eq(1L));
    }

    // VERSION CONFLICTS

    @Test
    void returnsConflictForStalePutVersion() throws Exception {

        when(service.put(any(), eq(4L), any()))
                .thenThrow(new ApiException(
                        ApiErrorCode.VERSION_CONFLICT,
                        Map.of("cartVersion",
                                "Refresh the cart and try again")));

        var response = mvc.perform(
                        put(PATH + "/items/4")
                                .contentType("application/json")
                                .content("""
                                        {
                                          "quantity": 2,
                                          "cartVersion": 0
                                        }
                                        """))
                .andReturn().getResponse();

        assertEquals(409, response.getStatus());

        verify(service).put(
                any(),
                eq(4L),
                eq(new CartDtos.ChangeItem(2, 0L)));
    }

    @Test
    void returnsConflictForStaleDeleteVersion()
            throws Exception {

        when(service.delete(any(), eq(4L), eq(0L)))
                .thenThrow(new ApiException(
                        ApiErrorCode.VERSION_CONFLICT,
                        Map.of("cartVersion",
                                "Refresh the cart and try again")));

        var response = mvc.perform(
                        delete(PATH + "/items/4")
                                .param("cartVersion", "0"))
                .andReturn().getResponse();

        assertEquals(409, response.getStatus());

        verify(service).delete(any(), eq(4L), eq(0L));
    }

    // MEDICINE NOT FOUND

    @Test
    void returnsNotFoundForUnavailableMedicine()
            throws Exception {

        when(service.put(any(), eq(999L), any()))
                .thenThrow(new ApiException(
                        ApiErrorCode.RESOURCE_NOT_FOUND));

        var response = mvc.perform(
                        put(PATH + "/items/999")
                                .contentType("application/json")
                                .content("""
                                        {
                                          "quantity": 2,
                                          "cartVersion": 0
                                        }
                                        """))
                .andReturn().getResponse();

        assertEquals(404, response.getStatus());

        verify(service).put(
                any(),
                eq(999L),
                eq(new CartDtos.ChangeItem(2, 0L)));
    }
}
