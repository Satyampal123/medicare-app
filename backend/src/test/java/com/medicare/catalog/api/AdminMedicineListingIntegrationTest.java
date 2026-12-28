package com.medicare.catalog.api;

import static org.junit.jupiter.api.Assertions.*;

import com.medicare.catalog.domain.Category;
import com.medicare.catalog.domain.Medicine;
import com.medicare.catalog.persistence.MedicineRepository;
import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.*;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.*;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;

@TestPropertySource(properties = "spring.jpa.properties.hibernate.session_factory.statement_inspector="
        + "com.medicare.catalog.api.AdminMedicineListingIntegrationTest$SqlObserver")
class AdminMedicineListingIntegrationTest extends CategoryCreationFixture {
    @Autowired MedicineRepository medicines;
    @Value("${medicare.jwt.secret}") String secret;
    private final HttpClient http = HttpClient.newHttpClient();
    private final String tag = UUID.randomUUID().toString();
    private static final String PATH = "/admin/medicines";

    public static class SqlObserver implements StatementInspector {
        static volatile List<String> statements;

        @Override public String inspect(String sql) {
            var sink = statements;
            if (sink != null) sink.add(sql.toLowerCase(Locale.ROOT));
            return sql;
        }
    }

    private JsonNode get(String path, int status) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1" + path))
                .header("Authorization", "Bearer " + token).build();
        var res = http.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(status, res.statusCode(), path);
        var body = json.readTree(res.body());
        String id = res.headers().firstValue("X-Request-ID").orElseThrow();
        assertEquals(4, UUID.fromString(id).version());
        if (status != 200) assertEquals(id, body.get("requestId").asString());
        return body;
    }

    private long add(Category category, String name, String maker, int stock, boolean active) {
        var m = new Medicine(category, UUID.randomUUID().toString(), name, maker, "Box",
                "Full description " + tag, "private-" + tag, BigDecimal.valueOf(4500 + stock, 2), stock % 2 == 0);
        if (!active) m.deactivate();
        medicines.saveAndFlush(m);
        db.update("update medicines set stock=? where id=?", stock, m.id());
        return m.id();
    }

    private List<Long> ids(JsonNode page) {
        var result = new ArrayList<Long>();
        for (var row : page.get("items")) result.add(row.get("id").asLong());
        return result;
    }

    private void expect(String query, List<Long> expected) throws Exception {
        var page = get(PATH + "?" + query, 200);
        assertEquals(expected, ids(page), query);
        assertEquals(expected.size(), page.get("totalElements").asLong());
        assertEquals(expected.isEmpty() ? 0 : 1, page.get("totalPages").asInt());
    }

    @Test
    void activityAndStockMatrixRespectsBothSearchAndCategory() throws Exception {
        var c = categories.saveAndFlush(new Category("Main " + tag));
        var other = categories.saveAndFlush(new Category("Other " + tag));
        var all = new ArrayList<Long>();
        for (int stock : new int[]{0, 1, 9, 10, 11, 100}) all.add(add(c, tag, "Maker", stock, true));
        for (int stock : new int[]{0, 10, 11}) all.add(add(c, tag, "Maker", stock, false));
        add(other, tag, "Maker", 0, false);
        add(c, "Unrelated", "Other", 100, true);
        String base = "q=" + tag + "&categoryId=" + c.id();
        expect(base, all);
        expect(base + "&active=true", all.subList(0, 6));
        expect(base + "&active=false", all.subList(6, 9));
        expect(base + "&lowStock=true", all.subList(0, 4));
        expect(base + "&lowStock=false", all.subList(4, 9));
        expect(base + "&active=true&lowStock=true", all.subList(0, 4));
        expect(base + "&active=true&lowStock=false", all.subList(4, 6));
        expect(base + "&active=false&lowStock=true", List.of());
        expect(base + "&active=false&lowStock=false", all.subList(6, 9));
        var seen = new ArrayList<Long>();
        for (int page = 0; page <= 3; page++) {
            var result = get(PATH + "?" + base + "&lowStock=false&size=2&page=" + page, 200);
            assertEquals(5, result.get("totalElements").asInt());
            assertEquals(3, result.get("totalPages").asInt());
            if (page == 3) assertTrue(ids(result).isEmpty());
            seen.addAll(ids(result));
        }
        assertEquals(all.subList(4, 9), seen);
    }

    @Test
    void literalSearchAndPublicVisibilityStayDistinct() throws Exception {
        var c = new Category("Hidden " + tag);
        c.deactivate();
        categories.saveAndFlush(c);
        long a = add(c, tag + " A  B%", "Maker", 10, true);
        long b = add(c, "Other", tag + "_Labs", 11, false);
        add(c, tag + " A  BX", tag + "XLabs", 0, false);
        expect("q=%20" + tag + "%20a%20%20b%25%20", List.of(a));
        expect("q=" + tag + "_lABS", List.of(b));
        expect("q=" + tag + "absent", List.of());
        expect("categoryId=" + Long.MAX_VALUE, List.of());
        var item = get(PATH + "?q=" + tag + "_labs", 200).at("/items/0");
        assertEquals(c.name(), item.get("categoryName").asString());
        assertEquals(c.id().longValue(), item.get("categoryId").asLong());
        assertEquals("Full description " + tag, item.get("description").asString());
        assertEquals("45.11", item.get("price").asString());
        assertFalse(item.get("active").asBoolean());
        assertFalse(item.get("requiresPrescription").asBoolean());
        assertEquals(11, item.get("stock").asInt());
        assertTrue(item.get("imageUrl").isNull());
        assertEquals(14, item.size());
        assertFalse(item.has("imageKey"));
        var publicPage = get("/medicines?q=" + tag + "&categoryId=" + c.id(), 200);
        assertEquals(List.of(a), ids(publicPage));
        assertFalse(publicPage.at("/items/0").has("stock"));
        assertFalse(get("/medicines/" + a, 200).has("version"));
        get("/medicines/" + b, 404);
    }

    private List<?> snapshot() {
        return List.of("medicines", "categories", "inventory_movements", "audit_events").stream()
                .map(table -> db.queryForList("select * from " + table + " order by id")).toList();
    }

    @Test
    void pageFetchesCategoriesOnceAndLeavesAllBusinessRowsIntact() throws Exception {
        for (int i = 0; i < 4; i++) {
            var c = categories.saveAndFlush(new Category(tag + i));
            add(c, tag, "Maker", i, true);
        }
        var before = snapshot();
        var sql = new CopyOnWriteArrayList<String>();
        SqlObserver.statements = sql;
        try {
            assertEquals(3, ids(get(PATH + "?q=" + tag + "&size=3", 200)).size());
            assertEquals("INVALID_INPUT", get(PATH + "?active=TRUE", 400).get("code").asString());
        } finally {
            SqlObserver.statements = null;
        }
        assertEquals(before, snapshot());
        var catalog = sql.stream().filter(s -> s.contains("from medicines ")).toList();
        assertEquals(2, catalog.size());
        assertTrue(catalog.get(0).contains("join categories "));
        assertTrue(catalog.get(1).contains("count("));
        assertFalse(catalog.get(1).contains("join categories "));
        assertTrue(sql.stream().noneMatch(s -> s.contains("from categories ") || s.contains("for update")
                || s.contains("inventory_movements") || s.contains("audit_events")));
    }

    @Test
    void rejectsExpiredRevokedAndInactiveTokens() throws Exception {
        var valid = token;
        var now = Instant.now();
        var claims = new JWTClaimsSet.Builder().subject(Long.toString(actor)).claim("ver", users.findById(actor).orElseThrow().version())
                .issuer("medicare").audience("medicare-api").issueTime(Date.from(now.minusSeconds(901)))
                .expirationTime(Date.from(now.minusSeconds(1))).build();
        var expired = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        expired.sign(new MACSigner(Base64.getDecoder().decode(secret)));
        token = expired.serialize();
        get(PATH, 401);
        token = valid;
        db.update("update users set version=version+1 where id=?", actor);
        get(PATH, 401);
        token = jwt.issue(users.findById(actor).orElseThrow()).accessToken();
        db.update("update users set active=false where id=?", actor);
        get(PATH, 401);
    }
}
