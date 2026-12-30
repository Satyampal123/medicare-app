package com.medicare.inventory.api;

import static org.junit.jupiter.api.Assertions.*;

import com.medicare.catalog.domain.Category;
import java.net.http.HttpResponse;
import java.sql.SQLException;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataAccessException;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "spring.jpa.properties.hibernate.session_factory.statement_inspector="
        + "com.medicare.inventory.api.AdminInventoryAdjustmentConcurrencyTest$Observer")
class AdminInventoryAdjustmentConcurrencyTest extends InventoryFixture {
    public static class Observer implements StatementInspector {
        static volatile Consumer<String> hook = sql -> {};
        @Override public String inspect(String sql) {
            hook.accept(sql.toLowerCase(Locale.ROOT));
            return sql;
        }
    }

    private final ExecutorService pool = Executors.newFixedThreadPool(2);

    @AfterEach
    void cleanup() throws InterruptedException {
        Observer.hook = sql -> {};
        pool.shutdownNow();
        assertTrue(pool.awaitTermination(30, TimeUnit.SECONDS));
    }

    private static void await(CountDownLatch latch) {
        try {
            assertTrue(latch.await(12, TimeUnit.SECONDS), "Timed out waiting for SQL");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError(interrupted);
        }
    }


    @ParameterizedTest
    @ValueSource(strings = {"increase", "decrease", "mixed", "empty", "rollback", "patchFirst",
            "adjustFirst", "noop", "activation", "reassignment", "replay"})
    void serializesCompetingRequests(String scenario) throws Exception {
        boolean patchFirst = scenario.equals("patchFirst") || scenario.equals("noop");
        boolean noop = scenario.equals("noop");
        boolean rollback = scenario.equals("rollback");
        boolean activation = scenario.equals("activation");
        db.update("update medicines set stock=10, active=? where id=?", !activation, id);
        int firstDelta = switch (scenario) {
            case "decrease" -> -2;
            case "empty" -> -10;
            default -> 4;
        };
        int secondDelta = switch (scenario) {
            case "mixed", "decrease" -> -3;
            case "empty" -> -10;
            case "replay" -> 4;
            default -> 7;
        };
        Map<String, ?> patch = switch (scenario) {
            case "noop", "activation" -> Map.of("version", 0, "active", true);
            case "reassignment" -> Map.of("version", 0, "categoryId",
                    categories.saveAndFlush(new Category("Target " + key)).id());
            default -> Map.of("version", 0, "pack", "Changed");
        };
        boolean patchSecond = activation || scenario.equals("reassignment") || scenario.equals("adjustFirst");
        var held = new CountDownLatch(1);
        var contested = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var once = new AtomicBoolean(true);
        var connections = ConcurrentHashMap.<Long>newKeySet();
        // For a no-op, pause at the category lock after the medicine lock. Otherwise
        // pause just before inserting the audit, with all preceding writes flushed.
        Observer.hook = sql -> {
            boolean pause = noop ? sql.contains("from categories ") && sql.contains("for update")
                    : sql.contains("insert into audit_events");
            if (pause && once.getAndSet(false)) {
                connections.add(connection());
                held.countDown();
                await(release);
                if (rollback) throw new IllegalStateException("Abort holder during audit");
            }
        };
        var holder = pool.submit(() -> patchFirst ? send("PATCH", path, patch) : adjust(0, firstDelta));
        Future<HttpResponse<String>> waiter;
        try {
            await(held);
            Observer.hook = sql -> {
                if (sql.contains("from medicines ") && sql.contains("for update")) {
                    connections.add(connection());
                    var failure = assertThrows(DataAccessException.class, () -> db.queryForObject(
                            "select id from medicines where id=? for update nowait", Long.class, id));
                    assertEquals(3572, assertInstanceOf(SQLException.class, failure.getMostSpecificCause()).getErrorCode());
                    contested.countDown();
                }
            };
            waiter = pool.submit(() -> patchSecond ? send("PATCH", path, patch) : adjust(0, secondDelta));
            await(contested);
            assertEquals(2, connections.size());
            assertThrows(TimeoutException.class, () -> waiter.get(200, TimeUnit.MILLISECONDS));
        } finally {
            release.countDown();
        }
        var first = holder.get(35, TimeUnit.SECONDS);
        var second = waiter.get(35, TimeUnit.SECONDS);
        if (rollback) error(first, 500, "SERVER_ERROR");
        else if (patchFirst) assertEquals(200, first.statusCode());
        else success(first, firstDelta, 10 + firstDelta, 1);
        if (rollback || noop) success(second, secondDelta, 10 + secondDelta, 1);
        else error(second, 409, "VERSION_CONFLICT");

        int adjustments = scenario.equals("patchFirst") ? 0 : 1;
        assertEquals(adjustments, audits());
        assertEquals(adjustments, ledger().size());
        var current = row(id);
        assertEquals(1L, current.get("version"));
        assertEquals(category.id(), current.get("category_id"));
        assertEquals(!activation, current.get("active"));
        assertEquals(adjustments == 0 ? "Changed" : "Box", current.get("pack"));
        if (adjustments == 0) assertEquals(10, current.get("stock"));
        assertEquals(1, count("select count(*) from audit_events where target_id=? and target_type='MEDICINE' "
                + "and action <> 'MEDICINE_CREATED'", id));
    }

    private long connection() {
        return db.queryForObject("select connection_id()", Long.class);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void unrelatedMedicineOrInactiveCategoryCanProceed(boolean maintenance) throws Exception {
        long other = createMedicine(UUID.randomUUID().toString());
        if (maintenance) {
            db.update("update medicines set active=false where category_id=?", category.id());
            db.update("update categories set active=false where id=?", category.id());
        }
        var connections = ConcurrentHashMap.<Long>newKeySet();
        var held = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var once = new AtomicBoolean(true);
        Observer.hook = sql -> {
            if (sql.contains("insert into audit_events")) {
                connections.add(connection());
                if (once.getAndSet(false)) {
                    held.countDown();
                    await(release);
                }
            }
        };
        var holder = pool.submit(() -> adjust(0, 3));
        try {
            await(held);
            var concurrent = pool.submit(() -> maintenance
                    ? send("PATCH", "admin/categories/" + category.id(), Map.of("version", 0, "name", "Renamed " + key))
                    : send("POST", "admin/medicines/" + other + "/adjustments",
                            Map.of("version", 0, "delta", 8, "reason", "Independent")));
            assertEquals(maintenance ? 200 : 201, concurrent.get(8, TimeUnit.SECONDS).statusCode());
            assertEquals(2, connections.size());
        } finally {
            release.countDown();
        }
        success(holder.get(35, TimeUnit.SECONDS), 3, 3, 1);
        assertEquals(maintenance ? 0 : 8, row(other).get("stock"));
        assertEquals(!maintenance, categories.findById(category.id()).orElseThrow().active());
    }

    @Test
    void oneVersionedUpdateWithNoCategoryRead() throws Exception {
        var statements = new CopyOnWriteArrayList<String>();
        Observer.hook = statements::add;
        success(adjust(0, 5), 5, 5, 1);
        var writes = statements.stream().filter(sql -> sql.startsWith("update medicines")).toList();
        assertEquals(1, writes.size());
        assertTrue(writes.get(0).matches(".*where .*version.*"));
        assertTrue(statements.stream().noneMatch(sql -> sql.contains("from categories ")));
        int lock = index(statements, "for update");
        int update = statements.indexOf(writes.get(0));
        int movement = index(statements, "insert into inventory_movements");
        int audit = index(statements, "insert into audit_events");
        assertTrue(lock < update && update < movement && movement < audit);
    }

    private int index(List<String> statements, String fragment) {
        return statements.indexOf(statements.stream().filter(s -> s.contains(fragment)).findFirst().orElseThrow());
    }
}
