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

    @Test
    void supportsMedicineSearchAndCategoryFiltering() throws Exception {

        String unique = UUID.randomUUID().toString().substring(0, 8);

        var category = categories.saveAndFlush(
                new Category("Search-" + unique)
        );

        var medicine = medicines.saveAndFlush(
                new Medicine(
                        category,
                        "SEARCH-" + unique,
                        "Dolo-" + unique,
                        "Synthetic",
                        "Box",
                        "Test description",
                        "internal-image-key",
                        new BigDecimal("12.30"),
                        false
                )
        );

        var searchResponse = get("?q=" + unique);

        assertEquals(200, searchResponse.statusCode());

        var searchJson = json.readTree(searchResponse.body());

        assertEquals(1, searchJson.get("totalElements").asInt());

        assertEquals(
                medicine.id(),
                searchJson.get("items").get(0).get("id").asLong()
        );

        var categoryResponse = get(
                "?categoryId=" + category.id()
        );

        assertEquals(200, categoryResponse.statusCode());

        var categoryJson = json.readTree(categoryResponse.body());

        assertTrue(categoryJson.get("totalElements").asInt() >= 1);

        var combinedResponse = get(
                "?q=" + unique + "&categoryId=" + category.id()
        );

        assertEquals(200, combinedResponse.statusCode());

        var combinedJson = json.readTree(combinedResponse.body());

        assertEquals(1, combinedJson.get("totalElements").asInt());

        assertEquals(
                medicine.id(),
                combinedJson.get("items").get(0).get("id").asLong()
        );
    }
    @Test
    void treatsUnderscoreAsLiteralCharacter() throws Exception {

        String unique = UUID.randomUUID().toString().substring(0, 8);

        var category = categories.saveAndFlush(
                new Category("Wildcard-" + unique)
        );

        var matching = medicines.saveAndFlush(
                fixture(category, "Test_" + unique, false)
        );

        medicines.saveAndFlush(
                fixture(category, "TestX" + unique, false)
        );

        var response = get("?q=Test_" + unique);

        assertEquals(200, response.statusCode());

        var body = json.readTree(response.body());

        assertEquals(1, body.get("totalElements").asInt());

        assertEquals(
                matching.id(),
                body.get("items").get(0).get("id").asLong()
        );
    }
    @Test
    void treatsPercentAsLiteralCharacter() throws Exception {

        String unique = UUID.randomUUID().toString().substring(0, 8);

        var category = categories.saveAndFlush(
                new Category("Percent-" + unique)
        );

        var matching = medicines.saveAndFlush(
                fixture(category, "Test%" + unique, false)
        );

        medicines.saveAndFlush(
                fixture(category, "TestX" + unique, false)
        );

        var response = get("?q=Test%25" + unique);

        assertEquals(200, response.statusCode());

        var body = json.readTree(response.body());

        assertEquals(1, body.get("totalElements").asInt());

        assertEquals(
                matching.id(),
                body.get("items").get(0).get("id").asLong()
        );
    }
    @Test
    void searchesManufacturerCaseInsensitively() throws Exception {

        String unique = UUID.randomUUID().toString().substring(0, 8);

        var category = categories.saveAndFlush(
                new Category("Manufacturer-" + unique)
        );

        var medicine = medicines.saveAndFlush(
                new Medicine(
                        category,
                        "MFG-" + unique,
                        "Sample Medicine",
                        "CIPLA-" + unique,
                        "Box",
                        "Synthetic description",
                        "internal-image-key",
                        new BigDecimal("12.30"),
                        false
                )
        );

        var response = get("?q=cipla-" + unique);

        assertEquals(200, response.statusCode());

        var body = json.readTree(response.body());

        assertEquals(1, body.get("totalElements").asInt());

        assertEquals(
                medicine.id(),
                body.get("items").get(0).get("id").asLong()
        );
    }
    @Test
    void treatsBackslashAsLiteralCharacter() throws Exception {

        String unique = UUID.randomUUID().toString().substring(0, 8);

        var category = categories.saveAndFlush(
                new Category("Backslash-" + unique)
        );

        var matching = medicines.saveAndFlush(
                fixture(category, "Test\\" + unique, false)
        );

        medicines.saveAndFlush(
                fixture(category, "TestX" + unique, false)
        );

        var response = get("?q=Test%5C" + unique);

        assertEquals(200, response.statusCode());

        var body = json.readTree(response.body());

        assertEquals(1, body.get("totalElements").asInt());

        assertEquals(
                matching.id(),
                body.get("items").get(0).get("id").asLong()
        );
    }
}
