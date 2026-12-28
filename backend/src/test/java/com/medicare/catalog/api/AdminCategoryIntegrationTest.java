package com.medicare.catalog.api;

import static org.junit.jupiter.api.Assertions.*;

import com.medicare.auth.domain.User;
import com.medicare.auth.persistence.UserRepository;
import com.medicare.catalog.domain.Category;
import com.medicare.security.JwtService;
import org.springframework.security.crypto.password.PasswordEncoder;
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
class AdminCategoryIntegrationTest {
    @Autowired UserRepository users;
    @Autowired PasswordEncoder passwords;
    @Autowired JwtService jwt;
    @Value("${local.server.port}") int port;
    @Autowired CategoryRepository categories;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    private final HttpClient http = HttpClient.newHttpClient();

    private HttpResponse<String> get(String token, String query) throws Exception {
        var uri = URI.create("http://127.0.0.1:" + port + "/api/v1/admin/categories" + query);
        String client = UUID.randomUUID().toString();
        var request = HttpRequest.newBuilder(uri)
                .header("Authorization", "Bearer " + token).header("X-Request-ID", client).GET().build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofString());
        var ids = response.headers().allValues("X-Request-ID");
        assertEquals(1, ids.size());
        assertNotEquals(client, ids.get(0));
        assertEquals(4, UUID.fromString(ids.get(0)).version());
        assertTrue(response.headers().allValues("WWW-Authenticate").isEmpty());
        return response;
    }

    @Test
    void listsPersistedCategoriesWithoutChangingDataOrWritingAudits() throws Exception {
        String suffix = UUID.randomUUID().toString();
        var user = users.saveAndFlush(new User("Test Admin", suffix + "@example.test",
                passwords.encode(UUID.randomUUID().toString())));
        assertEquals(1, db.update("update users set role='ADMIN', version=version+1 where id=?", user.id()));
        var token = jwt.issue(users.findById(user.id()).orElseThrow()).accessToken();

        var hidden = new Category("Hidden " + suffix);
        hidden.deactivate();
        categories.saveAllAndFlush(List.of(new Category("Vitamins " + suffix), hidden,
                new Category("Care " + suffix), new Category("Nutrition " + suffix)));

        var before = snapshot();
        Long audits = db.queryForObject("select count(*) from audit_events", Long.class);
        for (Boolean active : new Boolean[]{null, true, false}) {
            var expected = before.stream().filter(c -> active == null || c.active() == active).toList();
            int pages = (expected.size() + 1) / 2;
            for (int page = 0; page <= pages; page++) {
                String filter = active == null ? "" : "&active=" + active;
                var response = get(token, "?page=" + page + "&size=2" + filter);
                assertEquals(200, response.statusCode());
                var items = expected.stream().skip(page * 2L).limit(2).toList();
                var body = Map.of("items", items, "page", page, "size", 2,
                        "totalElements", expected.size(), "totalPages", pages);
                assertEquals(json.readTree(json.writeValueAsString(body)), json.readTree(response.body()));
            }
        }
        assertEquals(before, snapshot());
        assertEquals(audits, db.queryForObject("select count(*) from audit_events", Long.class));
    }

    private List<AdminCategoryDtos.Response> snapshot() {
        return db.query("select id, name, active, version from categories order by name, id",
                (rs, row) -> new AdminCategoryDtos.Response(rs.getLong(1), rs.getString(2),
                        rs.getBoolean(3), rs.getLong(4)));
    }
}
