package com.medicare.inventory.api;

import static org.junit.jupiter.api.Assertions.*;

import com.medicare.auth.domain.User;
import com.medicare.inventory.application.AdminInventoryService;
import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.*;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

@TestPropertySource(properties = "spring.jpa.properties.hibernate.session_factory.statement_inspector="
        + "com.medicare.inventory.api.AdminInventoryHistoryIntegrationTest$Observer")
class AdminInventoryHistoryIntegrationTest extends InventoryFixture {
    public static class Observer implements StatementInspector {
        static volatile Consumer<String> hook = sql -> {};
        @Override public String inspect(String sql) {
            hook.accept(sql.toLowerCase(Locale.ROOT));
            return sql;
        }
    }

    @Autowired AdminInventoryService inventory;
    @Autowired PlatformTransactionManager transactions;

    @AfterEach
    void resetObserver() {
        Observer.hook = sql -> {};
    }

    private JsonNode history(String query) throws Exception {
        var response = send("GET", path + "/movements" + query, null);
        assertEquals(200, response.statusCode(), response.body());
        var page = json.readTree(response.body());
        assertEquals(Set.of("items", "page", "size", "totalElements", "totalPages"), page.propertyNames());
        return page;
    }

    private List<?> snapshot() {
        return List.of(row(id), ledger(), db.queryForList("select * from audit_events order by id"));
    }

    @Test
    void emptyAndMissing() throws Exception {
        var before = snapshot();
        var page = history("");
        assertEquals(0, page.get("totalElements").asLong());
        assertEquals(0, page.get("totalPages").asInt());
        assertTrue(page.get("items").isEmpty());
        error(send("GET", "admin/medicines/" + Long.MAX_VALUE + "/movements", null), 404, "RESOURCE_NOT_FOUND");
        assertEquals(before, snapshot());
    }

    @Test
    void historyMatchesStoredRowsAcrossPagesWithoutWrites() throws Exception {
        long other = createMedicine(UUID.randomUUID().toString());
        assertEquals(201, send("POST", "admin/medicines/" + other + "/adjustments",
                Map.of("version", 0, "delta", 3, "reason", "Other")).statusCode());
        int version = 0;
        for (int delta : List.of(10, -1, -5, -3, -1)) {
            assertEquals(201, adjust(version++, delta).statusCode());
        }
        // Force a tie and a timestamp that outranks a later ID in this disposable fixture.
        var rows = ledger();
        assertEquals(5, db.update("update inventory_movements set created_at=case when id=? then "
                + "'2026-01-02 00:00:00.123456' else '2026-01-01 00:00:00.120000' end where medicine_id=?",
                rows.get(0).get("id"), id));
        var expected = List.of(rows.get(0), rows.get(4), rows.get(3), rows.get(2), rows.get(1));
        var before = snapshot();
        for (int index = 0; index < 4; index++) {
            var page = history("?page=" + index + "&size=2&sort=id,asc");
            assertEquals(index, page.get("page").asInt());
            assertEquals(2, page.get("size").asInt());
            assertEquals(5, page.get("totalElements").asLong());
            assertEquals(3, page.get("totalPages").asInt());
            assertEquals(Math.max(0, Math.min(2, 5 - index * 2)), page.get("items").size());
            int pos = index * 2;
            for (var item : page.get("items")) {
                var saved = expected.get(pos++);
                assertEquals(Set.of("id","medicineId","kind","delta","balance","reason","actorId","createdAt"),
                        item.propertyNames());
                assertEquals(saved.get("id"), item.get("id").asLong());
                assertEquals(id, item.get("medicineId").asLong());
                assertEquals(actor, item.get("actorId").asLong());
                assertEquals("ADJUSTMENT", item.get("kind").asString());
                assertEquals(saved.get("delta"), item.get("delta").asInt());
                assertEquals(saved.get("balance"), item.get("balance").asInt());
                assertEquals(saved.get("reason"), item.get("reason").asString());
                var time = db.queryForObject("select created_at from inventory_movements where id=?",
                        LocalDateTime.class, saved.get("id"));
                assertEquals(time.toInstant(ZoneOffset.UTC), Instant.parse(item.get("createdAt").asString()));
            }
        }
        assertEquals(before, snapshot());
    }

    @Test
    void inactiveHistoryUsesBoundedQueriesAcrossDistinctActors() throws Exception {
        db.update("update medicines set stock=30, active=false where id=?", id);
        db.update("update categories set active=false where id=?", category.id());
        String original = token;
        var second = users.saveAndFlush(new User("Other", UUID.randomUUID() + "@example.test",
                passwords.encode(UUID.randomUUID().toString())));
        db.update("update users set role='ADMIN', version=version+1 where id=?", second.id());
        token = jwt.issue(users.findById(second.id()).orElseThrow()).accessToken();
        String reason = "Café  गणना";
        assertEquals(201, send("POST", path + "/adjustments",
                Map.of("version", 0, "delta", -2, "reason", reason)).statusCode());
        token = original;
        db.update("update users set active=false where id=?", second.id());
        assertEquals(201, adjust(1, 5).statusCode());
        var before = snapshot();
        var sql = new ArrayList<String>();
        Observer.hook = sql::add;
        var result = inventory.history(id, 0, 2);
        resetObserver();
        assertEquals(2, result.totalElements());
        assertEquals(actor, result.items().get(0).actorId());
        assertEquals(second.id().longValue(), result.items().get(1).actorId());
        assertEquals(reason, result.items().get(1).reason());
        assertEquals(28, result.items().get(1).balance());
        System.out.println("HISTORY SQL " + sql);
        assertEquals(3, sql.size(), sql.toString());
        assertTrue(sql.get(0).contains("count(") && sql.get(0).contains(" from medicines "));
        assertTrue(sql.get(1).contains(" from inventory_movements ") && sql.get(1).contains(" order by "));
        assertTrue(sql.get(2).contains("count(") && sql.get(2).contains(" from inventory_movements "));
        assertTrue(sql.stream().allMatch(s -> s.startsWith("select ") && !s.contains(" join ")));
        assertEquals(reason, history("").at("/items/1/reason").asString());
        assertEquals(before, snapshot());
        var plan = db.queryForList("explain select id, medicine_id, actor_id, kind, delta, balance, reason, created_at "
                + "from inventory_movements where medicine_id=? order by created_at desc, id desc limit 20", id);
        System.out.println("HISTORY EXPLAIN " + plan);
        assertEquals("medicine_id,created_at,id", db.queryForObject(
                "select group_concat(column_name order by seq_in_index) from information_schema.statistics "
                + "where table_schema=database() and table_name='inventory_movements' "
                + "and index_name='ix_movements_medicine_time'", String.class));
    }

    @Value("${medicare.jwt.secret}") String secret;

    @Test
    void invalidCredentialsFailBeforePagination() throws Exception {
        var now = Instant.now();
        var claims = new JWTClaimsSet.Builder().subject(Long.toString(actor)).claim("ver", 1)
                .issuer("medicare").audience("medicare-api").issueTime(Date.from(now.minusSeconds(901)))
                .expirationTime(Date.from(now.minusSeconds(1))).build();
        var expired = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        expired.sign(new MACSigner(Base64.getDecoder().decode(secret)));
        String valid = token;
        token = expired.serialize();
        error(send("GET", path + "/movements?page=-1", null), 401, "UNAUTHORIZED");
        token = valid;
        db.update("update users set version=version+1 where id=?", actor);
        error(send("GET", path + "/movements", null), 401, "UNAUTHORIZED");
        token = jwt.issue(users.findById(actor).orElseThrow()).accessToken();
        db.update("update users set active=false where id=?", actor);
        error(send("GET", path + "/movements", null), 401, "UNAUTHORIZED");
    }

    @Test
    void uncommittedMovementAndMedicineLockDoNotBlockHistory() {
        var before = snapshot();
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            status.setRollbackOnly();
            db.update("update medicines set stock=1, version=version+1 where id=?", id);
            db.update("insert into inventory_movements(medicine_id,actor_id,kind,delta,balance,reason,created_at) "
                    + "values (?,?,'ADJUSTMENT',1,1,'Pending',utc_timestamp(6))", id, actor);
            assertEquals(1, ledger().size());
            try {
                assertEquals(0, history("").get("totalElements").asLong());
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
        assertEquals(before, snapshot());
    }

    @Test
    void snapshotSurvivesCommitBetweenContentAndCount() throws Exception {
        assertEquals(201, adjust(0, 5).statusCode());
        var counting = new CountDownLatch(1);
        var committed = new CountDownLatch(1);
        Observer.hook = sql -> {
            if (sql.contains(" from inventory_movements ") && sql.contains("count(")) {
                counting.countDown();
                try {
                    assertTrue(committed.await(12, TimeUnit.SECONDS));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError(e);
                }
            }
        };
        var pool = Executors.newSingleThreadExecutor();
        try {
            var reader = pool.submit(() -> history("?size=1"));
            assertTrue(counting.await(12, TimeUnit.SECONDS));
            assertEquals(201, adjust(1, -1).statusCode());
            committed.countDown();
            var snapshot = reader.get(12, TimeUnit.SECONDS);
            assertEquals(1, snapshot.get("totalElements").asLong());
            assertEquals(5, snapshot.at("/items/0/balance").asInt());
            assertEquals(2, history("").get("totalElements").asLong());
            assertEquals(2, audits());
        } finally {
            committed.countDown();
            pool.shutdownNow();
            assertTrue(pool.awaitTermination(15, TimeUnit.SECONDS));
        }
    }
}
