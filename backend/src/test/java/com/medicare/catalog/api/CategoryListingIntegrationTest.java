package com.medicare.catalog.api;

import static org.junit.jupiter.api.Assertions.*;

import com.medicare.catalog.domain.Category;
import com.medicare.catalog.persistence.CategoryRepository;
import com.medicare.support.IsolatedMySqlInitializer;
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
class CategoryListingIntegrationTest {
    @Value("${local.server.port}") int port;
    @Autowired CategoryRepository categories;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    private final HttpClient http = HttpClient.newHttpClient();

    private HttpResponse<String> get(String query) throws Exception {
        var uri = URI.create("http://127.0.0.1:" + port + "/api/v1/categories" + query);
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

    @Test
    void activeCategoriesAcrossPagesMatchDatabaseWithoutWrites() throws Exception {
        String suffix = UUID.randomUUID().toString();
        var hidden = new Category("Hidden " + suffix);
        hidden.deactivate();
        categories.saveAllAndFlush(List.of(new Category("Vitamins " + suffix), hidden,
                new Category("Care " + suffix), new Category("Nutrition " + suffix)));

        // Other integration tests can commit categories in this disposable schema.
        var expected = db.query("select id, name from categories where active = 1 order by name, id",
                (rs, row) -> new CategoryDtos.Summary(rs.getLong(1), rs.getString(2)));
        assertTrue(expected.size() >= 3);
        long before = categories.count();
        Long audits = db.queryForObject("select count(*) from audit_events", Long.class);
        int pages = (expected.size() + 1) / 2;
        for (int page = 0; page <= pages; page++) {
            var response = get("?page=" + page + "&size=2");
            assertEquals(200, response.statusCode());
            var items = expected.stream().skip(page * 2L).limit(2).toList();
            var body = Map.of("items", items, "page", page, "size", 2,
                    "totalElements", expected.size(), "totalPages", pages);
            assertEquals(json.readTree(json.writeValueAsString(body)), json.readTree(response.body()));
        }
        assertEquals(before, categories.count());
        assertEquals(audits, db.queryForObject("select count(*) from audit_events", Long.class));
    }

    @Test
    void invalidSizeReturnsCorrelatedBadRequest() throws Exception {
        var response = get("?size=101");
        assertEquals(400, response.statusCode());
        var error = json.readTree(response.body());
        assertEquals("INVALID_INPUT", error.get("code").asString());
        assertEquals("Invalid value", error.get("fieldErrors").get("size").asString());
        assertEquals(response.headers().firstValue("X-Request-ID").orElseThrow(),
                error.get("requestId").asString());
    }
}
