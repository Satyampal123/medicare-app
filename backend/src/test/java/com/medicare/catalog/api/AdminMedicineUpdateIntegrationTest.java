package com.medicare.catalog.api;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.doAnswer;

import com.medicare.audit.application.AuditContextResolver;
import com.medicare.catalog.domain.Category;
import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.net.http.HttpResponse;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

abstract class MedicineUpdateFixture extends MedicineCreationFixture {
    long id;
    String path;

    @BeforeEach
    void historicalMedicine() {
        id = seed(category.id(), true);
        path = "admin/medicines/" + id;
    }

    long seed(long categoryId, boolean active) {
        String sku = "MC373-" + UUID.randomUUID();
        db.update("""
                insert into medicines(category_id,sku,name,manufacturer,pack,description,image_key,price,stock,
                    requires_prescription,active,version,created_at,updated_at)
                values(?,?,'  Historical Medicine  ','  Example Pharma  ','  10 tablets  ','  Original description  ',
                    '  private/synthetic-image.png  ',25,15,false,?,4,'2025-01-01','2025-01-01')
                """, categoryId, sku, active);
        return db.queryForObject("select id from medicines where sku=?", Long.class, sku);
    }

    Map<String, Object> row() {
        return db.queryForMap("select * from medicines where id=?", id);
    }

    HttpResponse<String> patch(Map<String, ?> fields) throws Exception {
        return send("PATCH", path, fields);
    }

    void success(HttpResponse<String> response, long version, String... actions) {
        assertEquals(200, response.statusCode(), response.body());
        var body = json.readTree(response.body());
        assertEquals(14, body.size());
        assertEquals(id, body.get("id").asLong());
        assertEquals(version, body.get("version").asLong());
        assertTrue(body.get("imageUrl").isNull());
        assertFalse(response.body().contains("synthetic-image"));
        var events = db.queryForList("select * from audit_events where correlation_id=? order by id", requestId(response));
        assertEquals(List.of(actions), events.stream().map(e -> e.get("action")).toList());
        for (var event : events) {
            assertEquals(actor, event.get("actor_id"));
            assertEquals("MEDICINE", event.get("target_type"));
            assertEquals(id, event.get("target_id"));
            assertEquals("SUCCESS", event.get("outcome"));
        }
    }
}

class AdminMedicineUpdateIntegrationTest extends MedicineUpdateFixture {
    private static final String META = "MEDICINE_METADATA_UPDATED";
    private static final String PRICE = "MEDICINE_PRICE_CHANGED";

    @ParameterizedTest
    @ValueSource(strings = {"price","name","categoryId","requiresPrescription","active","combined","noop"})
    void preservesExactHistoricalValues(String field) throws Exception {
        var other = categories.saveAndFlush(new Category("Other " + key));
        var expected = row();
        assertEquals("  private/synthetic-image.png  ", expected.get("image_key"));
        assertEquals("  Historical Medicine  ", expected.get("name"));
        assertEquals(15, expected.get("stock"));
        var data = new HashMap<String, Object>();
        data.put("version", 4);
        var actions = new ArrayList<String>();
        if (field.equals("categoryId")) {
            data.put(field, other.id());
            expected.put("category_id", other.id());
            actions.add(META);
        }
        if (field.equals("requiresPrescription")) {
            data.put(field, true);
            expected.put("requires_prescription", true);
            actions.add(META);
        }
        if (field.equals("name") || field.equals("combined")) {
            data.put("name", "  New  Name!  ");
            expected.put("name", "New  Name!");
            actions.add(META);
        }
        if (field.equals("price") || field.equals("combined")) {
            data.put("price", "30.00");
            expected.put("price", new java.math.BigDecimal("30.00"));
            actions.add(PRICE);
        }
        if (field.equals("active") || field.equals("combined")) {
            data.put("active", false);
            expected.put("active", false);
            actions.add("MEDICINE_DEACTIVATED");
        }
        if (actions.isEmpty()) data.put("price", "25");
        success(patch(data), actions.isEmpty() ? 4 : 5, actions.toArray(String[]::new));
        var actual = row();
        if (!actions.isEmpty()) {
            expected.put("version", 5L);
            assertNotEquals(expected.remove("updated_at"), actual.remove("updated_at"));
        }
        assertEquals(expected, actual);
        for (var c : List.of(category, other)) assertEquals(0, categories.findById(c.id()).orElseThrow().version());
        if (field.equals("requiresPrescription")) {
            success(patch(Map.of("version", 5, field, false)), 6, META);
            assertFalse(medicines.findById(id).orElseThrow().requiresPrescription());
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {1,2,3})
    void rollsBackEveryAuditPosition(int position) throws Exception {
        var before = row();
        var index = new AtomicInteger();
        doAnswer(call -> index.incrementAndGet() == position
                ? new AuditContextResolver.AuditContext(-1L, UUID.randomUUID()) : call.callRealMethod())
                .when(resolver).resolveCurrentAdmin();
        error(patch(Map.of("version", 4, "name", "New", "price", "0.01", "active", false)), 500, "SERVER_ERROR");
        assertEquals(position, index.get());
        assertEquals(before, row());
        assertEquals(0, count("select count(*) from audit_events where target_type='MEDICINE' and target_id=?", id));
    }

    @Test
    void precedenceAndInactiveCategoryRepair() throws Exception {
        var before = row();
        error(send("PATCH", "admin/medicines/" + Long.MAX_VALUE, Map.of("version", 4)), 400, "INVALID_INPUT");
        error(send("PATCH", "admin/medicines/" + Long.MAX_VALUE, Map.of("version", 4, "active", true)),
                404, "RESOURCE_NOT_FOUND");
        error(patch(Map.of("version", 3, "categoryId", Long.MAX_VALUE)), 409, "VERSION_CONFLICT");
        error(patch(Map.of("version", 3, "active", true)), 409, "VERSION_CONFLICT");
        error(patch(Map.of("version", 4, "categoryId", Long.MAX_VALUE)), 404, "RESOURCE_NOT_FOUND");
        for (String field : List.of("sku","stock")) {
            error(patch(Map.of("version", 4, field, before.get(field), "active", false)), 400, "INVALID_INPUT");
        }
        assertEquals(before, row());
        db.update("update categories set active=false where id=?", category.id());
        error(patch(Map.of("version", 4, "active", true)), 409, "RESOURCE_CONFLICT");
        success(patch(Map.of("version", 4, "active", false)), 5, "MEDICINE_DEACTIVATED");
        error(send("GET", "medicines/" + id, null), 404, "RESOURCE_NOT_FOUND");
        success(patch(Map.of("version", 5, "price", "9999999999.99")), 6, PRICE);
        error(patch(Map.of("version", 6, "active", true)), 409, "RESOURCE_CONFLICT");
        var other = categories.saveAndFlush(new Category("Other " + key));
        db.update("update medicines set stock=0 where id=?", id);
        success(patch(Map.of("version", 6, "categoryId", other.id(), "active", true)), 7, META, "MEDICINE_ACTIVATED");
        var visible = send("GET", "medicines/" + id, null);
        assertEquals(200, visible.statusCode());
        assertFalse(json.readTree(visible.body()).get("inStock").asBoolean());
        error(patch(Map.of("version", 7, "categoryId", category.id(), "active", false)), 409, "RESOURCE_CONFLICT");
    }

    @Value("${medicare.jwt.secret}") String secret;

    @Test
    void rejectsExpiredRevokedAndInactiveIdentitiesBeforeWriting() throws Exception {
        var data = Map.of("version", 4, "active", false);
        var before = row();
        String valid = token;
        var now = java.time.Instant.now();
        var claims = new JWTClaimsSet.Builder().subject(Long.toString(actor)).claim("ver", 1)
                .issuer("medicare").audience("medicare-api").issueTime(Date.from(now.minusSeconds(901)))
                .expirationTime(Date.from(now.minusSeconds(1))).build();
        var expired = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        expired.sign(new MACSigner(Base64.getDecoder().decode(secret)));
        token = expired.serialize();
        assertEquals(401, patch(data).statusCode());
        token = valid;
        assertEquals(1, db.update("update users set version=version+1 where id=?", actor));
        assertEquals(401, patch(data).statusCode());
        token = jwt.issue(users.findById(actor).orElseThrow()).accessToken();
        assertEquals(1, db.update("update users set active=false where id=?", actor));
        assertEquals(401, patch(data).statusCode());
        assertEquals(before, row());
    }

    @Test
    void rollbackAtCommitAfterSuccessfulAudits() throws Exception {
        var before = row();
        doAnswer(call -> {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void beforeCommit(boolean readOnly) {
                    db.update("update medicines set stock=-1 where id=?", id);
                }
            });
            return call.callRealMethod();
        }).when(resolver).resolveCurrentAdmin();
        error(patch(Map.of("version", 4, "pack", "new")), 500, "SERVER_ERROR");
        assertEquals(before, row());
        assertEquals(0, count("select count(*) from audit_events where actor_id=?", actor));
    }

    @ParameterizedTest
    @ValueSource(strings = {"manufacturer", "description", "pack"})
    void editsSingleTextThenRecognizesNormalizedNoop(String field) throws Exception {
        success(patch(Map.of("version", 4, field, "  New  text ")), 5, META);
        var stored = row();
        assertEquals("New  text", stored.get(field));
        success(patch(Map.of("version", 5, field, " New  text ", "categoryId", category.id(),
                "active", true, "price", "25.0")), 5);
        assertEquals(stored, row());
    }

    private int results(String query) throws Exception {
        var result = send("GET", query, null);
        assertEquals(200, result.statusCode());
        return json.readTree(result.body()).get("totalElements").asInt();
    }

    @Test
    void editedFieldsDrivePublicAndAdministrativeFilters() throws Exception {
        var target = categories.saveAndFlush(new Category("Other " + key));
        success(patch(Map.of("version", 4, "categoryId", target.id(), "name", "Name" + key,
                "manufacturer", "Maker" + key, "requiresPrescription", true, "price", "0.01")), 5, META, PRICE);
        String query = "medicines?q=Name" + key;
        assertEquals(1, results(query + "&categoryId=" + target.id()));
        assertEquals(0, results(query + "&categoryId=" + category.id()));
        assertEquals(1, results("medicines?q=Maker" + key));
        var detail = json.readTree(send("GET", "medicines/" + id, null).body());
        assertEquals("0.01", detail.get("price").asString());
        assertTrue(detail.get("requiresPrescription").asBoolean());
        success(patch(Map.of("version", 5, "active", false)), 6, "MEDICINE_DEACTIVATED");
        assertEquals(0, results(query));
        assertEquals(1, results("admin/" + query + "&active=false&lowStock=false"));
        assertEquals(0, results("admin/" + query + "&active=true"));
        db.update("update medicines set stock=0 where id=?", id);
        success(patch(Map.of("version", 6, "active", true)), 7, "MEDICINE_ACTIVATED");
        assertEquals(1, results("admin/" + query + "&active=true&lowStock=true"));
    }
}
