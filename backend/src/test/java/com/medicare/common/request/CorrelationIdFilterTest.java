package com.medicare.common.request;

import static org.junit.jupiter.api.Assertions.*;

import jakarta.servlet.ServletException;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class CorrelationIdFilterTest {
    private final CorrelationIdFilter filter = new CorrelationIdFilter();

    @Test
    void ignoresClientHeadersAndPropagatesOneServerUuidBeforeCommit() throws Exception {
        var request = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();
        String client = UUID.randomUUID().toString();
        request.addHeader("X-Request-ID", client);
        request.addHeader("X-Request-ID", "untrusted");
        filter.doFilter(request, response, (req, res) -> {
            UUID id = RequestIds.get(request).orElseThrow();
            assertEquals(4, id.version());
            assertNotEquals(client, id.toString());
            assertEquals(List.of(id.toString()), response.getHeaders("X-Request-ID"));
            assertEquals(id.toString(), MDC.get("requestId"));
            res.flushBuffer();
        });
        assertTrue(response.isCommitted());
        assertNull(MDC.get("requestId"));
    }

    @Test
    void preservesOtherMdcValuesAndSeparatesRequestsOnSameThread() throws Exception {
        try (var ignored = MDC.putCloseable("testKey", "keep")) {
            var first = new MockHttpServletResponse();
            var second = new MockHttpServletResponse();
            for (var response : List.of(first, second)) {
                filter.doFilter(new MockHttpServletRequest(), response, (req, res) -> {
                    assertEquals("keep", MDC.get("testKey"));
                    assertEquals(response.getHeader("X-Request-ID"), MDC.get("requestId"));
                });
                assertNull(MDC.get("requestId"));
                assertEquals("keep", MDC.get("testKey"));
            }
            assertNotEquals(first.getHeader("X-Request-ID"), second.getHeader("X-Request-ID"));
        }
    }

    @Test
    void nestedFilteringKeepsTheOuterContextAndSingleHeader() throws Exception {
        var request = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> {
            String id = MDC.get("requestId");
            filter.doFilter(req, res, (inner, out) -> assertEquals(id, MDC.get("requestId")));
            assertEquals(id, MDC.get("requestId"));
            assertEquals(List.of(id), response.getHeaders("X-Request-ID"));
        });
        assertNull(MDC.get("requestId"));
    }

    @Test
    void clearsMdcAndPropagatesFailure() {
        var response = new MockHttpServletResponse();
        var failure = new ServletException("test failure");
        assertSame(failure, assertThrows(ServletException.class, () ->
                filter.doFilter(new MockHttpServletRequest(), response, (req, res) -> {
                    assertNotNull(MDC.get("requestId"));
                    throw failure;
                })));
        assertNotNull(response.getHeader("X-Request-ID"));
        assertNull(MDC.get("requestId"));
    }

    @Test
    void missingRequestOrAttributeReturnsEmpty() {
        assertTrue(RequestIds.get(null).isEmpty());
        var request = new MockHttpServletRequest();
        request.addHeader("X-Request-ID", UUID.randomUUID().toString());
        assertTrue(RequestIds.get(request).isEmpty());
    }
}
