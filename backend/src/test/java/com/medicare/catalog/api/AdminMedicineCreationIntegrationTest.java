package com.medicare.catalog.api;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.doAnswer;

import com.medicare.audit.application.AuditContextResolver;
import com.medicare.catalog.domain.Category;
import com.medicare.catalog.persistence.MedicineRepository;
import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.*;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.*;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

abstract class MedicineCreationFixture extends CategoryCreationFixture {
    @Autowired MedicineRepository medicines;
    @MockitoSpyBean AuditContextResolver resolver;
    private final HttpClient client = HttpClient.newHttpClient();
    final String key = UUID.randomUUID().toString();
    Category category;
    int movements;

    @BeforeEach
    void prepareCategory() {
        category = categories.saveAndFlush(new Category("Creation " + key));
        movements = count("select count(*) from inventory_movements");
    }

    @AfterEach
    void noInventoryChanges() {
        assertEquals(movements, count("select count(*) from inventory_movements"));
    }

    int count(String sql, Object... args) {
        return db.queryForObject(sql, Integer.class, args);
    }

    Map<String, Object> fields(long id, String sku) {
        return new HashMap<>(Map.of("categoryId", id, "sku", sku, "name", "  Product-" + key,
                "manufacturer", "Maker-" + key + " ", "pack", " Box ", "description", " Sample ",
                "price", "25.5", "requiresPrescription", true));
    }

    HttpResponse<String> send(String method, String path, Map<String, ?> body) throws Exception {
        String supplied = UUID.randomUUID().toString();
        var builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/" + path))
                .timeout(Duration.ofSeconds(30)).header("X-Request-ID", supplied);
        if (path.startsWith("admin/")) builder.header("Authorization", "Bearer " + token);
        if (body != null) builder.header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        var response = client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(1, response.headers().allValues("X-Request-ID").size());
        String id = requestId(response);
        assertNotEquals(supplied, id);
        assertEquals(4, UUID.fromString(id).version());
        if (response.statusCode() >= 400) {
            assertEquals(id, json.readTree(response.body()).get("requestId").asString());
            assertEquals(0, count("select count(*) from audit_events where correlation_id=?", id));
        }
        return response;
    }

    HttpResponse<String> create(Map<String, ?> data) throws Exception {
        return send("POST", "admin/medicines", data);
    }

    HttpResponse<String> deactivate() throws Exception {
        return send("PATCH", "admin/categories/" + category.id(), Map.of("active", false, "version", category.version()));
    }

    void error(HttpResponse<String> response, int status, String code) {
        assertEquals(status, response.statusCode(), response.body());
        assertEquals(code, json.readTree(response.body()).get("code").asString());
    }

    long created(HttpResponse<String> response) {
        assertEquals(201, response.statusCode(), response.body());
        long id = json.readTree(response.body()).get("id").asLong();
        assertTrue(id > 0);
        assertEquals(List.of("/api/v1/medicines/" + id), response.headers().allValues("Location"));
        var event = db.queryForMap("select * from audit_events where correlation_id=?", requestId(response));
        assertEquals(actor, event.get("actor_id"));
        assertEquals("MEDICINE_CREATED", event.get("action"));
        assertEquals("MEDICINE", event.get("target_type"));
        assertEquals(id, event.get("target_id"));
        assertEquals("SUCCESS", event.get("outcome"));
        assertNotNull(event.get("created_at"));
        return id;
    }
}

class AdminMedicineCreationIntegrationTest extends MedicineCreationFixture {
    @Value("${medicare.jwt.secret}") String secret;

    @Test
    void persistsAndPublishesOnlyApprovedFields() throws Exception {
        var response = create(fields(category.id(), " " + key + " "));
        long id = created(response);
        var expected = new AdminMedicineDtos.Response(id, category.id(), category.name(), key, "Product-" + key,
                "Maker-" + key, "Box", "Sample", null, "25.50", 0, true, true, 0);
        assertEquals(json.readTree(json.writeValueAsBytes(expected)), json.readTree(response.body()));
        assertEquals(1, count("select count(*) from medicines where category_id=?", category.id()));
        var saved = medicines.findById(id).orElseThrow();
        assertEquals(new java.math.BigDecimal("25.50"), saved.price());
        assertNull(saved.imageKey());
        assertEquals(0, saved.stock());
        assertEquals(0, saved.version());
        assertTrue(saved.active());
        assertNotNull(saved.createdAt());
        assertNotNull(saved.updatedAt());
        var current = categories.findById(category.id()).orElseThrow();
        assertTrue(current.active());
        assertEquals(category.version(), current.version());
        for (String query : List.of("medicines?q=Product-" + key, "medicines?q=Maker-" + key,
                "medicines?categoryId=" + category.id(), "admin/medicines?categoryId=" + category.id() + "&lowStock=true")) {
            var page = send("GET", query, null);
            assertEquals(200, page.statusCode());
            var data = json.readTree(page.body());
            assertEquals(1, data.get("totalElements").asInt());
            assertEquals(id, data.at("/items/0/id").asLong());
            if (query.startsWith("admin")) assertEquals(0, data.at("/items/0/stock").asInt());
        }
        var detail = send("GET", "medicines/" + id, null);
        assertEquals(200, detail.statusCode());
        var card = json.readTree(detail.body());
        assertFalse(card.get("inStock").asBoolean());
        for (String field : List.of("stock", "version", "imageKey")) assertFalse(card.has(field));
        error(deactivate(), 409, "RESOURCE_CONFLICT");
    }

    @Test
    void rejectsInvalidCategoriesAndInputWithoutWrites() throws Exception {
        var bad = fields(category.id(), key);
        bad.put("stock", 0);
        error(create(bad), 400, "INVALID_INPUT");
        error(create(fields(Long.MAX_VALUE, key)), 404, "RESOURCE_NOT_FOUND");
        assertEquals(200, deactivate().statusCode());
        error(create(fields(category.id(), key)), 409, "RESOURCE_CONFLICT");
        assertFalse(medicines.existsBySku(key));
    }

    @Test
    void globalSkuUsesDatabaseCollation() throws Exception {
        var other = categories.saveAndFlush(new Category("Other " + key));
        String sku = "Cafe-" + key;
        long first = created(create(fields(category.id(), sku)));
        for (String duplicate : List.of(sku, sku.toUpperCase(Locale.ROOT), " " + sku + " ")) {
            error(create(fields(category.id(), duplicate)), 409, "RESOURCE_CONFLICT");
        }
        error(create(fields(other.id(), sku)), 409, "RESOURCE_CONFLICT");
        var inactive = medicines.findById(first).orElseThrow();
        inactive.deactivate();
        medicines.saveAndFlush(inactive);
        error(create(fields(other.id(), sku)), 409, "RESOURCE_CONFLICT");
        created(create(fields(other.id(), "Caf\u00e9-" + key)));
        assertEquals(2, count("select count(*) from medicines where name=?", "Product-" + key));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.01", "9999999999.99", "25"})
    void persistsBoundaries(String price) throws Exception {
        String symbol = "\ud83d\udc8a";
        var data = fields(category.id(), symbol.repeat(28) + key);
        data.put("name", symbol.repeat(160));
        data.put("manufacturer", symbol.repeat(160));
        data.put("pack", symbol.repeat(100));
        data.put("description", "\u20ac".repeat(21845));
        data.put("price", price);
        data.put("requiresPrescription", false);
        var saved = medicines.findById(created(create(data))).orElseThrow();
        assertEquals(new java.math.BigDecimal(price).setScale(2), saved.price());
        assertFalse(saved.requiresPrescription());
        for (var entry : Map.of("sku", saved.sku(), "name", saved.name(), "manufacturer", saved.manufacturer(),
                "pack", saved.pack(), "description", saved.description()).entrySet()) {
            assertEquals(data.get(entry.getKey()), entry.getValue());
        }
        data.put("description", saved.description() + "X");
        error(create(data), 400, "INVALID_INPUT");
    }

    @ParameterizedTest
    @ValueSource(strings = {"actor", "foreignKey", "commit"})
    void rollsBackAlreadyFlushedMedicine(String failure) throws Exception {
        var observed = new java.util.concurrent.atomic.AtomicBoolean();
        doAnswer(call -> {
            assertEquals(1, count("select count(*) from medicines where sku=?", key));
            observed.set(true);
            if (failure.equals("actor")) throw new IllegalStateException("Actor unavailable");
            if (failure.equals("foreignKey")) return new AuditContextResolver.AuditContext(-1, UUID.randomUUID());
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void beforeCommit(boolean readOnly) {
                    db.update("update medicines set stock=-1 where sku=?", key);
                }
            });
            return call.callRealMethod();
        }).when(resolver).resolveCurrentAdmin();
        error(create(fields(category.id(), key)), 500, "SERVER_ERROR");
        assertTrue(observed.get());
        assertFalse(medicines.existsBySku(key));
        assertEquals(0, count("select count(*) from audit_events where actor_id=?", actor));
    }

    @Test
    void rejectsExpiredRevokedAndInactiveIdentitiesBeforeWriting() throws Exception {
        var data = fields(category.id(), key);
        String valid = token;
        var now = java.time.Instant.now();
        var claims = new JWTClaimsSet.Builder().subject(Long.toString(actor)).claim("ver", 1)
                .issuer("medicare").audience("medicare-api").issueTime(Date.from(now.minusSeconds(901)))
                .expirationTime(Date.from(now.minusSeconds(1))).build();
        var expired = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        expired.sign(new MACSigner(Base64.getDecoder().decode(secret)));
        token = expired.serialize();
        assertEquals(401, create(data).statusCode());
        token = valid;
        assertEquals(1, db.update("update users set version=version+1 where id=?", actor));
        assertEquals(401, create(data).statusCode());
        token = jwt.issue(users.findById(actor).orElseThrow()).accessToken();
        assertEquals(1, db.update("update users set active=false where id=?", actor));
        assertEquals(401, create(data).statusCode());
        assertFalse(medicines.existsBySku(key));
    }
}
