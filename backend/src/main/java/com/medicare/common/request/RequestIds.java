package com.medicare.common.request;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Optional;
import java.util.UUID;

public final class RequestIds {
    public static final String HEADER = "X-Request-ID";
    public static final String MDC_KEY = "requestId";
    private static final String ATTRIBUTE = RequestIds.class.getName() + ".id";

    private RequestIds() {}

    public static Optional<UUID> get(HttpServletRequest request) {
        return request != null && request.getAttribute(ATTRIBUTE) instanceof UUID id
                ? Optional.of(id) : Optional.empty();
    }

    static UUID getOrCreate(HttpServletRequest request) {
        return get(request).orElseGet(() -> {
            UUID id = UUID.randomUUID();
            request.setAttribute(ATTRIBUTE, id);
            return id;
        });
    }
}
