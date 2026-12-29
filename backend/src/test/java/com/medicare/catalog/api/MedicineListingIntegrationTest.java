package com.medicare.catalog.api;


import static org.junit.jupiter.api.Assertions.*;

import com.medicare.catalog.domain.Category;
import com.medicare.catalog.persistence.CategoryRepository;
import com.medicare.support.IsolatedMySqlInitializer;
import com.medicare.catalog.domain.Medicine;
import com.medicare.catalog.persistence.MedicineRepository;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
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
class MedicineListingIntegrationTest {
    @Value("${local.server.port}") int port;
    @Autowired CategoryRepository categories;
    @Autowired MedicineRepository medicines;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    private final HttpClient http = HttpClient.newHttpClient();

    private HttpResponse<String> get(String query) throws Exception {
        var uri = URI.create("http://127.0.0.1:" + port + "/api/v1/medicines" + query);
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

    private Medicine fixture(Category category, String name, boolean prescription) {
        return new Medicine(category, UUID.randomUUID().toString(), name, "Synthetic", "Box",
                "private description", "internal-image-key", new BigDecimal("12.30"), prescription);
    }

    @Test
    void readsOnlyActiveCardsWithStableTiesAndLeavesDataUnchanged() throws Exception {
        var category = categories.saveAndFlush(new Category("Test-" + UUID.randomUUID()));
        var hidden = fixture(category, "Hidden", false);
        hidden.deactivate();
        medicines.saveAllAndFlush(List.of(fixture(category, "Zeta", false), hidden,
                fixture(category, "Alpha", true), fixture(category, "Alpha", false)));

        var expected = db.query("""
                select id, category_id, sku, name, manufacturer, pack, price, stock, requires_prescription
                from medicines where active = 1 order by name, id
                """, (rs, row) -> new MedicineDtos.Summary(rs.getLong(1), rs.getLong(2), rs.getString(3),
                        rs.getString(4), rs.getString(5), rs.getString(6), null, rs.getString(7),
                        rs.getInt(8) > 0, rs.getBoolean(9)));
        assertTrue(expected.size() >= 3);
        var before = db.queryForList("select * from medicines order by id");
        var audits = db.queryForObject("select count(*) from audit_events", Long.class);
        var movements = db.queryForObject("select count(*) from inventory_movements", Long.class);
        for (int page = 0; page <= expected.size(); page++) {
            var response = get("?page=" + page + "&size=1");
            assertEquals(200, response.statusCode());
            var items = expected.stream().skip(page).limit(1).toList();
            var body = Map.of("items", items, "page", page, "size", 1,
                    "totalElements", expected.size(), "totalPages", expected.size());
            assertEquals(json.readTree(json.writeValueAsString(body)), json.readTree(response.body()));
        }
        assertEquals(before, db.queryForList("select * from medicines order by id"));
        assertEquals(audits, db.queryForObject("select count(*) from audit_events", Long.class));
        assertEquals(movements, db.queryForObject("select count(*) from inventory_movements", Long.class));
    }

    private void assertPage(String query, int page, int size, int total, Medicine... expected) throws Exception {
        var response = get(query);
        assertEquals(200, response.statusCode(), query);
        var result = json.readTree(response.body());
        assertEquals(page, result.get("page").asInt());
        assertEquals(size, result.get("size").asInt());
        assertEquals(total, result.get("totalElements").asInt());
        assertEquals((total + size - 1) / size, result.get("totalPages").asInt());
        var items = result.get("items");
        assertTrue(items.isArray());
        assertEquals(expected.length, items.size());
        for (int i = 0; i < expected.length; i++) {
            assertEquals(expected[i].id().longValue(), items.get(i).get("id").asLong());
        }
    }

    @Test
    void combinesLiteralNameAndManufacturerSearchWithCategoryAcrossPages() throws Exception {
        String key = UUID.randomUUID().toString();
        var first = categories.saveAndFlush(new Category("First " + key));
        var other = categories.saveAndFlush(new Category("Other " + key));
        var a = fixture(first, "Paracetamol " + key + " Tablet", true);
        var b = fixture(first, a.name(), false);
        var maker = new Medicine(first, UUID.randomUUID().toString(), "Capsule",
                "Labs " + key + " Pharma", "Pack", "Sample", null, BigDecimal.TEN, false);
        var unrelated = fixture(first, "Zinc 10%_a", false);
        var outside = fixture(other, "Drops " + key, false);
        var hidden = fixture(first, "Inactive " + key, false);
        hidden.deactivate();
        medicines.saveAllAndFlush(List.of(a, b, maker, unrelated, outside, hidden));

        String category = "categoryId=" + first.id();
        String combined = "?q=" + key + "&" + category;
        assertPage("?q=RaCeTaMoL&" + category, 0, 20, 2, a, b);
        assertPage("?q=LaBs&" + category, 0, 20, 1, maker);
        assertPage("?q=" + key, 0, 20, 4, maker, outside, a, b);
        assertPage("?" + category, 0, 20, 4, maker, a, b, unrelated);
        assertPage(combined, 0, 20, 3, maker, a, b);
        assertPage(combined + "&size=2&page=0", 0, 2, 3, maker, a);
        assertPage(combined + "&size=2&page=1", 1, 2, 3, b);
        assertPage("?q=%25&" + category, 0, 20, 1, unrelated);
        assertPage("?q=_&" + category, 0, 20, 1, unrelated);
        assertPage("?q=absent-" + key, 0, 20, 0);
        assertPage("?categoryId=" + Long.MAX_VALUE, 0, 20, 0);
    }

    @ParameterizedTest
    @ValueSource(strings = {"\\", "_", "%"})
    void searchesForEmbeddedLiteralCharacters(String literal) throws Exception {
        String key = UUID.randomUUID().toString();
        var category = categories.saveAndFlush(new Category("Literal " + key));
        String term = "Test" + literal + key;
        var match = fixture(category, term, false);
        var competitor = fixture(category, "TestX" + key, false);
        var hidden = fixture(category, term, false);
        hidden.deactivate();
        medicines.saveAllAndFlush(List.of(match, competitor, hidden));

        assertPage("?q=" + URLEncoder.encode(term, StandardCharsets.UTF_8), 0, 20, 1, match);
    }

    @ParameterizedTest
    @ValueSource(strings = {"?q=%20%20", "?categoryId=0", "?q=&categoryId=invalid"})
    void rejectsInvalidFilters(String query) throws Exception {
        var response = get(query);
        assertEquals(400, response.statusCode());
        var fields = new TreeMap<String, String>();
        if (query.contains("q=")) fields.put("q", "Invalid value");
        if (query.contains("categoryId=")) fields.put("categoryId", "Invalid value");
        assertEquals(Map.of("code", "INVALID_INPUT", "message", "Check your input and try again.",
                "fieldErrors", fields, "requestId", response.headers().firstValue("X-Request-ID").orElseThrow()),
                json.readValue(response.body(), Map.class));
    }
}
