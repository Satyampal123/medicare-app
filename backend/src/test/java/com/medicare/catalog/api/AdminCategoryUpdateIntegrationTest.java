package com.medicare.catalog.api;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.doAnswer;

import com.medicare.audit.application.AuditContextResolver;
import com.medicare.catalog.domain.Category;
import com.medicare.catalog.domain.Medicine;
import com.medicare.catalog.persistence.MedicineRepository;
import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.*;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.*;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

abstract class CategoryUpdateFixture extends CategoryCreationFixture {
    @Autowired MedicineRepository medicines;
    final HttpClient client = HttpClient.newHttpClient();

    Category category() {
        var saved = categories.saveAndFlush(new Category("Category " + UUID.randomUUID()));
        return categories.findById(saved.id()).orElseThrow();
    }

    Medicine medicine(Category category, boolean active) {
        var medicine = new Medicine(category, UUID.randomUUID().toString(), "Sample", "Maker", "Box",
                "Fixture", null, BigDecimal.ONE, false);
        if (!active) medicine.deactivate();
        return medicines.saveAndFlush(medicine);
    }

    URI uri(String path) {
        return URI.create("http://127.0.0.1:" + port + "/api/v1/" + path);
    }

    HttpResponse<String> patch(long id, Map<String, ?> body) throws Exception {
        String supplied = UUID.randomUUID().toString();
        var request = HttpRequest.newBuilder(uri("admin/categories/" + id)).timeout(Duration.ofSeconds(25))
                .header("Authorization", "Bearer " + token).header("Content-Type", "application/json")
                .header("X-Request-ID", supplied).header("X-Actor-ID", "-1")
                .method("PATCH", HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build();
        var result = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertNotEquals(supplied, requestId(result));
        assertEquals(4, UUID.fromString(requestId(result)).version());
        return result;
    }

    void events(HttpResponse<String> result, long id, String... expected) {
        var rows = db.queryForList("select * from audit_events where correlation_id=? order by id", requestId(result));
        assertEquals(expected.length, rows.size());
        for (int i = 0; i < expected.length; i++) {
            var row = rows.get(i);
            assertEquals(expected[i], row.get("action"));
            assertEquals(actor, row.get("actor_id"));
            assertEquals("CATEGORY", row.get("target_type"));
            assertEquals(id, row.get("target_id"));
            assertEquals("SUCCESS", row.get("outcome"));
        }
    }

    void error(HttpResponse<String> result, int status, String code) {
        assertEquals(status, result.statusCode());
        var body = json.readTree(result.body());
        assertEquals(Set.of("code", "message", "requestId", "fieldErrors"), body.propertyNames());
        assertEquals(requestId(result), body.get("requestId").asString());
        assertEquals(code, body.get("code").asString());
        events(result, 0);
    }

    Category verify(HttpResponse<String> result, Category before, String name, boolean active, String... actions) {
        assertEquals(200, result.statusCode());
        var saved = categories.findById(before.id()).orElseThrow();
        assertEquals(name, saved.name());
        assertEquals(active, saved.active());
        assertEquals(before.version() + (actions.length == 0 ? 0 : 1), saved.version());
        assertEquals(before.createdAt(), saved.createdAt());
        if (actions.length == 0) assertEquals(before.updatedAt(), saved.updatedAt());
        var expected = new AdminCategoryDtos.Response(saved.id(), name, active, saved.version());
        assertEquals(json.readTree(json.writeValueAsString(expected)), json.readTree(result.body()));
        events(result, saved.id(), actions);
        return saved;
    }

    void unchanged(Category before) {
        var after = categories.findById(before.id()).orElseThrow();
        assertEquals(before.name(), after.name());
        assertEquals(before.version(), after.version());
        assertEquals(before.active(), after.active());
        assertEquals(before.updatedAt(), after.updatedAt());
    }
}

class AdminCategoryUpdateIntegrationTest extends CategoryUpdateFixture {
    @MockitoSpyBean AuditContextResolver resolver;
    @Value("${medicare.jwt.secret}") String secret;

    private void publicCategory(Category category) throws Exception {
        int page = 0;
        int pages;
        do {
            var response = client.send(HttpRequest.newBuilder(uri("categories?size=100&page=" + page++)).build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(200, response.statusCode());
            var data = json.readTree(response.body());
            pages = data.get("totalPages").asInt();
            for (var item : data.get("items")) {
                if (item.get("id").asLong() == category.id()) {
                    assertTrue(category.active());
                    assertEquals(category.name(), item.get("name").asString());
                    return;
                }
            }
        } while (page < pages);
        assertFalse(category.active());
    }

    @Test
    void renameAndToggleWithOneIncrementPerRequest() throws Exception {
        var c = category();
        String name = "Care &  Aid " + UUID.randomUUID() + "💊".repeat(52);
        assertEquals(100, name.codePointCount(0, name.length()));
        c = verify(patch(c.id(), Map.of("version", c.version(), "name", "\u2003" + name + " ")),
                c, name, true, "CATEGORY_RENAMED");
        publicCategory(c);
        String upper = name.toUpperCase(Locale.ROOT);
        c = verify(patch(c.id(), Map.of("version", c.version(), "name", upper, "active", true)),
                c, upper, true, "CATEGORY_RENAMED");
        c = verify(patch(c.id(), Map.of("version", c.version(), "name", name, "active", false)),
                c, name, false, "CATEGORY_RENAMED", "CATEGORY_DEACTIVATED");
        publicCategory(c);
        c = verify(patch(c.id(), Map.of("version", c.version(), "name", upper)), c, upper, false, "CATEGORY_RENAMED");
        c = verify(patch(c.id(), Map.of("version", c.version(), "name", name, "active", true)),
                c, name, true, "CATEGORY_RENAMED", "CATEGORY_ACTIVATED");
        publicCategory(c);
    }

    @Test
    void unchangedAndStaleRequests() throws Exception {
        var c = category();
        verify(patch(c.id(), Map.of("version", c.version(), "name", c.name())), c, c.name(), true);
        verify(patch(c.id(), Map.of("version", c.version(), "name", " " + c.name(), "active", true)), c, c.name(), true);
        long stale = c.version();
        c = verify(patch(c.id(), Map.of("version", stale, "active", false)), c, c.name(), false, "CATEGORY_DEACTIVATED");
        verify(patch(c.id(), Map.of("version", c.version(), "active", false)), c, c.name(), false);
        error(patch(c.id(), Map.of("version", stale, "active", false)), 409, "VERSION_CONFLICT");
        unchanged(c);
        c = verify(patch(c.id(), Map.of("version", c.version(), "active", true)), c, c.name(), true, "CATEGORY_ACTIVATED");
        verify(patch(c.id(), Map.of("version", c.version(), "active", true)), c, c.name(), true);
    }

    @Test
    void rejectsDuplicatesAndInvalidInput() throws Exception {
        var c = category();
        var other = category();
        var hidden = new Category("Inactive " + UUID.randomUUID());
        hidden.deactivate();
        categories.saveAndFlush(hidden);
        for (String name : List.of(other.name(), other.name().toUpperCase(Locale.ROOT), " " + other.name(), hidden.name())) {
            error(patch(c.id(), Map.of("version", c.version(), "name", name)), 409, "RESOURCE_CONFLICT");
        }
        for (String field : List.of("id", "createdAt", "updatedAt", "actorId", "role", "correlationId", "requestId")) {
            error(patch(c.id(), Map.of("version", c.version(), "active", false, field, 1)), 400, "INVALID_INPUT");
        }
        for (String invalid : List.of("", "   ", "💊".repeat(101))) {
            error(patch(c.id(), Map.of("version", c.version(), "name", invalid)), 400, "INVALID_INPUT");
        }
        error(patch(Long.MAX_VALUE, Map.of("version", c.version(), "active", true)), 404, "RESOURCE_NOT_FOUND");
        unchanged(c);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void protectsMedicineReferences(boolean active) throws Exception {
        var c = category();
        var m = medicine(c, active);
        var movements = db.queryForList("select * from inventory_movements where medicine_id=?", m.id());
        var result = patch(c.id(), Map.of("version", c.version(), "name", "New " + c.name(), "active", false));
        if (active) {
            error(result, 409, "RESOURCE_CONFLICT");
            error(patch(c.id(), Map.of("version", c.version(), "active", false)), 409, "RESOURCE_CONFLICT");
            unchanged(c);
        } else {
            c = verify(result, c, "New " + c.name(), false, "CATEGORY_RENAMED", "CATEGORY_DEACTIVATED");
        }
        publicCategory(c);
        var saved = medicines.findById(m.id()).orElseThrow();
        assertEquals(m.version(), saved.version());
        assertEquals(m.stock(), saved.stock());
        assertEquals(active, saved.active());
        assertEquals(c.id(), db.queryForObject("select category_id from medicines where id=?", Long.class, m.id()));
        assertEquals(movements, db.queryForList("select * from inventory_movements where medicine_id=?", m.id()));
        var detail = client.send(HttpRequest.newBuilder(uri("medicines/" + m.id())).build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(active ? 200 : 404, detail.statusCode());
        var list = client.send(HttpRequest.newBuilder(uri("medicines?categoryId=" + c.id())).build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, list.statusCode());
        assertEquals(active ? 1 : 0, json.readTree(list.body()).get("totalElements").asInt());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    void foreignKeyFailureRollsBackFlushedChangesAndEarlierAudit(int failAt) throws Exception {
        var c = category();
        var count = new AtomicInteger();
        var observed = new AtomicInteger(-1);
        doAnswer(call -> {
            var context = (AuditContextResolver.AuditContext) call.callRealMethod();
            if (count.incrementAndGet() != failAt) return context;
            observed.set(db.queryForObject("select count(*) from audit_events a join categories c on c.id=a.target_id "
                    + "where a.correlation_id=? and a.action='CATEGORY_RENAMED' and c.id=? and c.active=0",
                    Integer.class, context.requestId().toString(), c.id()));
            return new AuditContextResolver.AuditContext(-1L, context.requestId());
        }).when(resolver).resolveCurrentAdmin();
        var response = patch(c.id(), Map.of("name", "Change " + c.name(), "version", c.version(), "active", false));
        error(response, 500, "SERVER_ERROR");
        assertEquals(failAt, count.get());
        assertEquals(failAt - 1, observed.get());
        unchanged(c);
    }

    @Test
    void rejectsExpiredRevokedAndInactiveTokens() throws Exception {
        var c = category();
        var request = Map.of("active", false, "version", c.version());
        var valid = token;
        var now = Instant.now();
        var claims = new JWTClaimsSet.Builder().subject(Long.toString(actor)).claim("ver", users.findById(actor).orElseThrow().version())
                .issuer("medicare").audience("medicare-api").issueTime(Date.from(now.minusSeconds(901)))
                .expirationTime(Date.from(now.minusSeconds(1))).build();
        var expired = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        expired.sign(new MACSigner(Base64.getDecoder().decode(secret)));
        token = expired.serialize();
        error(patch(c.id(), request), 401, "UNAUTHORIZED");
        token = valid;
        db.update("update users set version=version+1 where id=?", actor);
        error(patch(c.id(), request), 401, "UNAUTHORIZED");
        token = jwt.issue(users.findById(actor).orElseThrow()).accessToken();
        db.update("update users set active=false where id=?", actor);
        error(patch(c.id(), request), 401, "UNAUTHORIZED");
        unchanged(c);
    }
}
