package com.medicare.catalog.api;

import static org.junit.jupiter.api.Assertions.*;

import com.medicare.catalog.domain.Category;
import com.medicare.catalog.persistence.CategoryRepository;
import com.medicare.support.IsolatedMySqlInitializer;
import com.medicare.catalog.domain.Medicine;
import com.medicare.catalog.persistence.MedicineRepository;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "server.address=127.0.0.1",
    "spring.datasource.url=${TEST_DB_URL}",
    "spring.datasource.username=${TEST_DB_USERNAME}",
    "spring.datasource.password=${TEST_DB_PASSWORD}",
    "medicare.jwt.secret=${TEST_JWT_SECRET}"
})
@ContextConfiguration(initializers = IsolatedMySqlInitializer.class)
class MedicineDetailIntegrationTest {
    @Value("${local.server.port}") int port;
    @Autowired CategoryRepository categories;
    @Autowired MedicineRepository medicines;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    private final HttpClient http = HttpClient.newHttpClient();

    private HttpResponse<String> get(String id) throws Exception {
        var uri = URI.create("http://127.0.0.1:" + port + "/api/v1/medicines/" + id);
        String client = UUID.randomUUID().toString();
        var request = HttpRequest.newBuilder(uri).header("X-Request-ID", client).GET().build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofString());
        var ids = response.headers().allValues("X-Request-ID");
        assertEquals(1, ids.size());
        assertNotEquals(client, ids.get(0));
        assertEquals(4, UUID.fromString(ids.get(0)).version());
        assertTrue(response.headers().allValues("WWW-Authenticate").isEmpty());
        return response;
    }

    private Medicine fixture(boolean active) {
        var category = categories.saveAndFlush(new Category("Detail " + UUID.randomUUID()));
        var medicine = new Medicine(category, UUID.randomUUID().toString(), "Sample", "Maker", "Box",
                "Detail description", "private-key", new BigDecimal("12.30"), true);
        if (!active) medicine.deactivate();
        return medicines.saveAndFlush(medicine);
    }

    private List<?> snapshot() {
        return List.of(db.queryForList("select * from medicines order by id"),
                db.queryForList("select id, role, active, version, updated_at from users order by id"),
                db.queryForObject("select count(*) from audit_events", Long.class),
                db.queryForObject("select count(*) from inventory_movements", Long.class));
    }

    @Test
    void returnsActiveOutOfStockMedicineWithoutChangingData() throws Exception {
        var medicine = fixture(true);
        var before = snapshot();
        var response = get(medicine.id().toString());
        assertEquals(200, response.statusCode());
        var expected = new MedicineDtos.Detail(medicine.id(), medicine.category().id(), medicine.sku(),
                "Sample", "Maker", "Box", "Detail description", null, "12.30", false, true);
        assertEquals(json.readTree(json.writeValueAsString(expected)), json.readTree(response.body()));
        assertEquals(before, snapshot());
    }

    @Test
    void missingAndInactiveMedicinesAreIndistinguishable() throws Exception {
        var hidden = fixture(false);
        var before = snapshot();
        for (Long id : List.of(hidden.id(), Long.MAX_VALUE)) {
            var response = get(id.toString());
            assertEquals(404, response.statusCode());
            assertEquals(Map.of("code", "RESOURCE_NOT_FOUND", "message", "Resource not found.",
                    "fieldErrors", Map.of(), "requestId", response.headers().firstValue("X-Request-ID").orElseThrow()),
                    json.readValue(response.body(), Map.class));
        }
        assertEquals(before, snapshot());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "9223372036854775808"})
    void rejectsInvalidNumericId(String id) throws Exception {
        var response = get(id);
        assertEquals(400, response.statusCode());
        assertEquals(Map.of("code", "INVALID_INPUT", "message", "Check your input and try again.",
                "fieldErrors", Map.of("id", "Invalid value"),
                "requestId", response.headers().firstValue("X-Request-ID").orElseThrow()),
                json.readValue(response.body(), Map.class));
    }
}
