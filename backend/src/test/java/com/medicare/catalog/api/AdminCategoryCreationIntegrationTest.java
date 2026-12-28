package com.medicare.catalog.api;

import static org.junit.jupiter.api.Assertions.*;

import com.medicare.audit.application.AuditContextResolver;
import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.*;
import com.medicare.auth.domain.User;
import com.medicare.common.request.RequestIds;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import static org.mockito.Mockito.doReturn;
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
abstract class CategoryCreationFixture {
    @Autowired UserRepository users;
    @Autowired PasswordEncoder passwords;
    @Autowired JwtService jwt;
    @Value("${local.server.port}") int port;
    @Autowired CategoryRepository categories;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    private final HttpClient http = HttpClient.newHttpClient();

    long actor;
    String token;

    @BeforeEach
    void administrator() {
        var user = users.saveAndFlush(new User("Test Admin", UUID.randomUUID() + "@example.test",
                passwords.encode(UUID.randomUUID().toString())));
        actor = user.id();
        assertEquals(1, db.update("update users set role='ADMIN', version=version+1 where id=?", actor));
        token = jwt.issue(users.findById(actor).orElseThrow()).accessToken();
    }

    HttpResponse<String> post(Map<String, ?> fields) throws Exception {
        var uri = URI.create("http://127.0.0.1:" + port + "/api/v1/admin/categories");
        String client = UUID.randomUUID().toString();
        var request = HttpRequest.newBuilder(uri).timeout(java.time.Duration.ofSeconds(20))
                .header("Authorization", "Bearer " + token).header(RequestIds.HEADER, client)
                .header("X-Actor-ID", "-1").header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(fields))).build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofString());
        String id = requestId(response);
        assertNotEquals(client, id);
        assertEquals(4, UUID.fromString(id).version());
        if (response.statusCode() != 201) {
            assertEquals(id, json.readTree(response.body()).get("requestId").asString());
            assertEquals(0, db.queryForObject("select count(*) from audit_events where correlation_id=?", Integer.class, id));
        }
        return response;
    }

    String requestId(HttpResponse<String> response) {
        return response.headers().firstValue(RequestIds.HEADER).orElseThrow();
    }

    long verifyCreated(HttpResponse<String> response, String name) {
        assertEquals(201, response.statusCode());
        assertTrue(response.headers().firstValue("Location").isEmpty());
        var body = json.readTree(response.body());
        long id = body.get("id").asLong();
        assertTrue(id > 0);
        assertEquals(json.readTree(json.writeValueAsString(new AdminCategoryDtos.Response(id, name, true, 0))), body);
        var saved = categories.findById(id).orElseThrow();
        assertEquals(name, saved.name());
        assertTrue(saved.active());
        assertEquals(0, saved.version());
        assertNotNull(saved.createdAt());
        assertNotNull(saved.updatedAt());
        var event = db.queryForMap("select * from audit_events where correlation_id=?", requestId(response));
        assertEquals(actor, event.get("actor_id"));
        assertEquals("CATEGORY_CREATED", event.get("action"));
        assertEquals("CATEGORY", event.get("target_type"));
        assertEquals(id, event.get("target_id"));
        assertEquals("SUCCESS", event.get("outcome"));
        return id;
    }
}

class AdminCategoryCreationIntegrationTest extends CategoryCreationFixture {
    @MockitoSpyBean AuditContextResolver resolver;
    @Value("${medicare.jwt.secret}") String secret;

    @Test
    void rejectsExpiredRevokedAndInactiveIdentitiesBeforeWriting() throws Exception {
        String name = "Denied " + UUID.randomUUID();
        String valid = token;
        var now = java.time.Instant.now();
        var claims = new JWTClaimsSet.Builder().subject(Long.toString(actor)).claim("ver", 1)
                .issuer("medicare").audience("medicare-api").issueTime(Date.from(now.minusSeconds(901)))
                .expirationTime(Date.from(now.minusSeconds(1))).build();
        var expired = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        expired.sign(new MACSigner(Base64.getDecoder().decode(secret)));
        token = expired.serialize();
        assertEquals(401, post(Map.of("name", name)).statusCode());
        token = valid;
        assertEquals(1, db.update("update users set version=version+1 where id=?", actor));
        assertEquals(401, post(Map.of("name", name)).statusCode());
        token = jwt.issue(users.findById(actor).orElseThrow()).accessToken();
        assertEquals(1, db.update("update users set active=false where id=?", actor));
        assertEquals(401, post(Map.of("name", name)).statusCode());
        assertFalse(categories.existsByNameIgnoreCase(name));
    }

    @Test
    void normalizesAndAppearsInBothListings() throws Exception {
        String name = "Care &  Aid " + UUID.randomUUID();
        long id = verifyCreated(post(Map.of("name", "\u2003" + name + "  ")), name);
        for (String path : List.of("categories", "admin/categories")) {
            boolean admin = path.startsWith("admin/");
            int pages;
            int page = 0;
            boolean found = false;
            do {
                var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port
                        + "/api/v1/" + path + "?size=100&page=" + page++));
                if (admin) request.header("Authorization", "Bearer " + token);
                var response = HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
                assertEquals(200, response.statusCode());
                var result = json.readTree(response.body());
                pages = result.get("totalPages").asInt();
                for (var item : result.get("items")) {
                    if (item.get("id").asLong() == id) {
                        assertEquals(name, item.get("name").asString());
                        assertEquals(admin ? Set.of("id", "name", "active", "version") : Set.of("id", "name"),
                                item.propertyNames());
                        found = true;
                    }
                }
            } while (!found && page < pages);
            assertTrue(found);
        }
    }

    @Test
    void unicodeLengthAfterStripping() throws Exception {
        String name = UUID.randomUUID() + "💊".repeat(64);
        verifyCreated(post(Map.of("name", "  " + name + "  ")), name);
        var invalid = post(Map.of("name", name + "x"));
        assertEquals(400, invalid.statusCode());
        assertEquals("Invalid value", json.readTree(invalid.body()).at("/fieldErrors/name").asString());
    }

    @Test
    void rejectsInjectedFieldsAndNonStrings() throws Exception {
        String name = "Rejected " + UUID.randomUUID();
        long count = categories.count();
        for (String field : List.of("id", "active", "version", "actorId", "role", "correlationId", "extra")) {
            assertEquals(400, post(Map.of("name", name, field, 1)).statusCode());
        }
        for (Object invalid : List.of(42, true, List.of("Care"), Map.of())) {
            var response = post(Map.of("name", invalid));
            assertEquals(400, response.statusCode());
            assertEquals("Invalid value", json.readTree(response.body()).at("/fieldErrors/name").asString());
        }
        assertEquals(count, categories.count());
    }

    @Test
    void duplicateNamesIncludingInactiveAreConflicts() throws Exception {
        String name = "Care " + UUID.randomUUID();
        var hidden = new Category("Hidden " + name);
        hidden.deactivate();
        categories.saveAllAndFlush(List.of(new Category(name), hidden));
        long count = categories.count();
        for (String duplicate : List.of(name, name.toUpperCase(Locale.ROOT), " " + name + " ", hidden.name())) {
            var response = post(Map.of("name", duplicate));
            assertEquals(409, response.statusCode());
            assertEquals("RESOURCE_CONFLICT", json.readTree(response.body()).get("code").asString());
        }
        assertEquals(count, categories.count());
        assertFalse(categories.findById(hidden.id()).orElseThrow().active());
    }

    @Test
    void invalidAuditActorRollsBackFlushedCategory() throws Exception {
        String name = "Rollback " + UUID.randomUUID();
        UUID correlation = UUID.randomUUID();
        doReturn(new AuditContextResolver.AuditContext(-1L, correlation)).when(resolver).resolveCurrentAdmin();
        var response = post(Map.of("name", name));
        assertEquals(500, response.statusCode());
        assertEquals("SERVER_ERROR", json.readTree(response.body()).get("code").asString());
        assertFalse(categories.existsByNameIgnoreCase(name));
        assertEquals(0, db.queryForObject("select count(*) from audit_events where correlation_id=?",
                Integer.class, correlation.toString()));
    }
}
