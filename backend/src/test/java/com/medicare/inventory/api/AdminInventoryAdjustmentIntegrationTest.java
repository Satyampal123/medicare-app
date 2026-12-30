package com.medicare.inventory.api;

import static org.junit.jupiter.api.Assertions.*;

import com.medicare.audit.application.AuditContextResolver;
import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.*;
import com.medicare.auth.domain.User;
import com.medicare.common.request.RequestIds;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import static org.mockito.Mockito.doAnswer;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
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
abstract class InventoryFixture {
    @Autowired UserRepository users;
    @Autowired PasswordEncoder passwords;
    @Autowired JwtService jwt;
    @Value("${local.server.port}") int port;
    @Autowired CategoryRepository categories;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    private final HttpClient client = HttpClient.newHttpClient();

    long actor;
    String token;

    private void administrator() {
        var user = users.saveAndFlush(new User("Test Admin", UUID.randomUUID() + "@example.test",
                passwords.encode(UUID.randomUUID().toString())));
        actor = user.id();
        assertEquals(1, db.update("update users set role='ADMIN', version=version+1 where id=?", actor));
        token = jwt.issue(users.findById(actor).orElseThrow()).accessToken();
    }

    @MockitoSpyBean AuditContextResolver resolver;
    final String key = UUID.randomUUID().toString();
    Category category;
    long id;
    String path;

    @BeforeEach
    void prepareMedicine() throws Exception {
        administrator();
        category = categories.saveAndFlush(new Category("Stock " + key));
        id = createMedicine(key);
        path = "admin/medicines/" + id;
    }

    long createMedicine(String sku) throws Exception {
        var response = send("POST", "admin/medicines", Map.of("categoryId", category.id(), "sku", sku,
                "name", "Item-" + sku, "manufacturer", "Maker", "pack", "Box", "description", "Test",
                "requiresPrescription", true, "price", "25.00"));
        assertEquals(201, response.statusCode(), response.body());
        var body = json.readTree(response.body());
        assertEquals(0, body.get("stock").asInt());
        assertEquals(0, body.get("version").asLong());
        return body.get("id").asLong();
    }

    String requestId(HttpResponse<String> response) {
        return response.headers().firstValue(RequestIds.HEADER).orElseThrow();
    }

    int count(String sql, Object... args) {
        return db.queryForObject(sql, Integer.class, args);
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

    void error(HttpResponse<String> response, int status, String code) {
        assertEquals(status, response.statusCode(), response.body());
        assertEquals(code, json.readTree(response.body()).get("code").asString());
    }

    HttpResponse<String> adjust(long version, int delta) throws Exception {
        return send("POST", path + "/adjustments", Map.of("version", version, "delta", delta, "reason", "  Count  A!  "));
    }

    Map<String, Object> row(long medicine) {
        return db.queryForMap("select * from medicines where id=?", medicine);
    }

    List<Map<String, Object>> ledger() {
        return db.queryForList("select * from inventory_movements where medicine_id=? order by id", id);
    }

    int audits() {
        return count("select count(*) from audit_events where target_id=? and target_type='MEDICINE' "
                + "and action in ('STOCK_INCREASED','STOCK_DECREASED')", id);
    }

    void success(HttpResponse<String> response, int delta, int stock, long version) {
        assertEquals(201, response.statusCode(), response.body());
        assertTrue(response.headers().allValues("Location").isEmpty());
        var body = json.readTree(response.body());
        assertEquals(Set.of("movement","stock","version"), body.propertyNames());
        assertEquals(stock, body.get("stock").asInt());
        assertEquals(version, body.get("version").asLong());
        var movement = body.get("movement");
        assertEquals(Set.of("id","medicineId","kind","delta","balance","reason","actorId","createdAt"),
                movement.propertyNames());
        var saved = db.queryForMap("select * from inventory_movements where id=?", movement.get("id").asLong());
        assertEquals(id, movement.get("medicineId").asLong());
        assertEquals(actor, movement.get("actorId").asLong());
        assertEquals("ADJUSTMENT", movement.get("kind").asString());
        assertEquals(delta, movement.get("delta").asInt());
        assertEquals(stock, movement.get("balance").asInt());
        assertEquals("Count  A!", movement.get("reason").asString());
        assertEquals(id, saved.get("medicine_id"));
        assertEquals(actor, saved.get("actor_id"));
        assertEquals("ADJUSTMENT", saved.get("kind"));
        assertEquals(delta, saved.get("delta"));
        assertEquals(stock, saved.get("balance"));
        assertEquals("Count  A!", saved.get("reason"));
        var timestamp = db.queryForObject("select created_at from inventory_movements where id=?",
                java.time.LocalDateTime.class, saved.get("id"));
        assertEquals(timestamp.toInstant(java.time.ZoneOffset.UTC), Instant.parse(movement.get("createdAt").asString()));
        var event = db.queryForMap("select * from audit_events where correlation_id=?", requestId(response));
        assertEquals(actor, event.get("actor_id"));
        assertEquals("MEDICINE", event.get("target_type"));
        assertEquals(id, event.get("target_id"));
        assertEquals("SUCCESS", event.get("outcome"));
        assertEquals(delta > 0 ? "STOCK_INCREASED" : "STOCK_DECREASED", event.get("action"));
        var stored = row(id);
        assertEquals(stock, stored.get("stock"));
        assertEquals(version, stored.get("version"));
    }
}

class AdminInventoryAdjustmentIntegrationTest extends InventoryFixture {
    @Test
    void reconcilesEveryBalanceAndPreservesHistory() throws Exception {
        int balance = 0;
        long version = 0;
        for (int delta : new int[]{100, 25, -5, -120, Integer.MAX_VALUE, -Integer.MAX_VALUE}) {
            var previous = ledger();
            balance += delta;
            success(adjust(version, delta), delta, balance, ++version);
            var current = ledger();
            assertEquals(version, current.size());
            assertEquals(version, audits());
            assertEquals(previous, current.subList(0, previous.size()));
            long running = 0;
            for (var entry : current) {
                running += (int) entry.get("delta");
                assertEquals(running, (int) entry.get("balance"));
            }
            assertEquals(balance, running);
        }
    }

    @Test
    void validationAndVersionPrecedencePreventDuplicateWrites() throws Exception {
        String missing = "admin/medicines/" + Long.MAX_VALUE + "/adjustments";
        error(send("POST", missing, Map.of()), 400, "INVALID_INPUT");
        error(send("POST", missing, Map.of("version", 0, "delta", 1, "reason", "Count")), 404, "RESOURCE_NOT_FOUND");
        error(send("PATCH", path, Map.of("version", 0, "stock", 6)), 400, "INVALID_INPUT");
        error(adjust(0, -1), 409, "RESOURCE_CONFLICT");
        success(adjust(0, Integer.MAX_VALUE), Integer.MAX_VALUE, Integer.MAX_VALUE, 1);
        var before = row(id);
        var first = ledger();
        error(adjust(0, Integer.MAX_VALUE), 409, "VERSION_CONFLICT");
        error(adjust(1, 1), 409, "RESOURCE_CONFLICT");
        error(adjust(1, Integer.MIN_VALUE), 409, "RESOURCE_CONFLICT");
        assertEquals(before, row(id));
        db.update("update medicines set version=? where id=?", Long.MAX_VALUE, id);
        error(adjust(Long.MAX_VALUE, -1), 409, "RESOURCE_CONFLICT");
        assertEquals(Long.MAX_VALUE, row(id).get("version"));
        assertEquals(Integer.MAX_VALUE, row(id).get("stock"));
        assertEquals(first, ledger());
        assertEquals(1, audits());
    }

    @Test
    void preservesHistoricalValuesWithOpeningBalanceAndInactiveCategory() throws Exception {
        db.update("update medicines set stock=15, active=false, name='  Legacy  ', manufacturer='  Maker  ', "
                + "pack='  Pack  ', description='  Text  ', image_key='  synthetic/key  ' where id=?", id);
        db.update("update categories set active=false where id=?", category.id());
        var expected = row(id);
        success(adjust(0, 5), 5, 20, 1);
        success(adjust(1, -3), -3, 17, 2);
        expected.put("stock", 15 + count("select sum(delta) from inventory_movements where medicine_id=?", id));
        expected.put("version", 2L);
        var after = row(id);
        assertNotEquals(expected.remove("updated_at"), after.remove("updated_at"));
        assertEquals(expected, after);
        assertEquals(0, count("select version from categories where id=?", category.id()));
    }

    @Test
    void visibilityTracksOnlyStockAndActivity() throws Exception {
        int stock = 0;
        long version = 0;
        String search = "medicines?q=" + key + "&categoryId=" + category.id();
        for (boolean active : List.of(true, false)) {
            if (!active) {
                assertEquals(200, send("PATCH", path, Map.of("version", version, "active", false)).statusCode());
                version++;
            }
            for (int target : new int[]{0, 1, 10, 11}) {
                if (stock != target) success(adjust(version, target - stock), target - stock, target, ++version);
                stock = target;
                var detail = send("GET", "medicines/" + id, null);
                assertEquals(active ? 200 : 404, detail.statusCode());
                var items = json.readTree(send("GET", search, null).body()).get("items");
                assertEquals(active ? 1 : 0, items.size());
                if (active) {
                    for (var value : List.of(items.get(0), json.readTree(detail.body()))) {
                        assertFalse(value.has("stock"));
                        assertEquals(stock > 0, value.get("inStock").asBoolean());
                        assertEquals("25.00", value.get("price").asString());
                        assertTrue(value.get("requiresPrescription").asBoolean());
                    }
                }
                var admin = json.readTree(send("GET", "admin/" + search + "&active=" + active, null).body());
                assertEquals(1, admin.get("totalElements").asInt());
                assertEquals(stock, admin.at("/items/0/stock").asInt());
                assertEquals(active, admin.at("/items/0/active").asBoolean());
                var low = json.readTree(send("GET", "admin/" + search + "&lowStock=true", null).body());
                assertEquals(active && stock <= 10 ? 1 : 0, low.get("totalElements").asInt());
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"medicine", "movement", "actor", "foreignKey", "commit"})
    void rollbackLeavesNoPartialRecords(String stage) throws Exception {
        long other = createMedicine(UUID.randomUUID().toString());
        var untouched = row(other);
        var before = row(id);
        var calls = new AtomicInteger();
        var beforeCommit = new java.util.concurrent.atomic.AtomicBoolean();
        doAnswer(call -> {
            if (calls.incrementAndGet() == 2) {
                assertEquals(5, count("select stock from medicines where id=?", id));
                assertEquals(1, ledger().size());
                if (stage.equals("actor")) throw new IllegalStateException("Actor unavailable");
                if (stage.equals("foreignKey")) return new AuditContextResolver.AuditContext(-1L, UUID.randomUUID());
                if (stage.equals("commit")) {
                    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                        @Override public void beforeCommit(boolean readOnly) {
                            assertEquals(1, audits());
                            beforeCommit.set(true);
                            db.update("update medicines set stock=-1 where id=?", id);
                        }
                    });
                }
            }
            return call.callRealMethod();
        }).when(resolver).resolveCurrentAdmin();

        // A fixture-specific trigger makes MySQL reject the actual write at the requested stage.
        String trigger = "fail_adjust_" + id;
        boolean writeFailure = stage.equals("medicine") || stage.equals("movement");
        if (writeFailure) {
            String operation = stage.equals("medicine") ? "update on medicines for each row if NEW.id="
                    : "insert on inventory_movements for each row if NEW.medicine_id=";
            db.execute("create trigger " + trigger + " before " + operation + id
                    + " then signal sqlstate '45000' set message_text='Fixture write failure'; end if");
        }
        try {
            error(adjust(0, 5), 500, "SERVER_ERROR");
        } finally {
            if (writeFailure) db.execute("drop trigger " + trigger);
        }
        assertEquals(writeFailure ? 1 : 2, calls.get());
        assertEquals(stage.equals("commit"), beforeCommit.get());
        assertEquals(before, row(id));
        assertEquals(untouched, row(other));
        assertTrue(ledger().isEmpty());
        assertEquals(0, audits());
    }

    @Value("${medicare.jwt.secret}") String secret;

    @Test
    void rejectsExpiredRevokedAndInactiveIdentitiesBeforeWriting() throws Exception {
        var before = row(id);
        String valid = token;
        var now = java.time.Instant.now();
        var claims = new JWTClaimsSet.Builder().subject(Long.toString(actor)).claim("ver", 1)
                .issuer("medicare").audience("medicare-api").issueTime(Date.from(now.minusSeconds(901)))
                .expirationTime(Date.from(now.minusSeconds(1))).build();
        var expired = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        expired.sign(new MACSigner(Base64.getDecoder().decode(secret)));
        token = expired.serialize();
        assertEquals(401, adjust(0, 1).statusCode());
        token = valid;
        assertEquals(1, db.update("update users set version=version+1 where id=?", actor));
        assertEquals(401, adjust(0, 1).statusCode());
        token = jwt.issue(users.findById(actor).orElseThrow()).accessToken();
        assertEquals(1, db.update("update users set active=false where id=?", actor));
        assertEquals(401, adjust(0, 1).statusCode());
        assertEquals(before, row(id));
    }
}
