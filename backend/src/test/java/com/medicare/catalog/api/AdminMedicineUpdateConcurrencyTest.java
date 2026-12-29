package com.medicare.catalog.api;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.doAnswer;

import com.medicare.audit.application.AuditContextResolver;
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
        + "com.medicare.catalog.api.AdminMedicineUpdateConcurrencyTest$Observer")
class AdminMedicineUpdateConcurrencyTest extends MedicineUpdateFixture {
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


    @Test
    void sqlShowsLockOrderAndOnlyOneVersionedWrite() throws Exception {
        var sql = new CopyOnWriteArrayList<String>();
        Observer.hook = sql::add;
        success(patch(Map.of("version", 4, "price", "25.0")), 4);
        assertEquals(0, sql.stream().filter(q -> q.startsWith("update medicines")).count());
        var locks = sql.stream().filter(q -> q.contains("for update")).toList();
        assertEquals(2, locks.size());
        assertTrue(locks.get(0).contains("from medicines "));
        assertTrue(locks.get(1).contains("from categories "));
        assertEquals(1, sql.stream().filter(q -> q.contains("from categories ")).count());

        var other = categories.saveAndFlush(new Category("Other " + key));
        sql.clear();
        success(patch(Map.of("version", 4, "categoryId", other.id(), "price", "25.5", "active", false)), 5,
                "MEDICINE_METADATA_UPDATED", "MEDICINE_PRICE_CHANGED", "MEDICINE_DEACTIVATED");
        var writes = sql.stream().filter(q -> q.startsWith("update medicines")).toList();
        assertEquals(1, writes.size());
        assertTrue(writes.get(0).matches(".*where .*version.*"));
        assertEquals(1, sql.stream().filter(q -> q.contains("from categories ") && q.contains("for update")).count());
        assertTrue(sql.indexOf(writes.get(0)) > sql.indexOf(sql.stream().filter(q -> q.contains("from categories ")).findFirst().orElseThrow()));
        sql.clear();
        success(patch(Map.of("version", 5, "active", false)), 5);
        assertFalse(sql.stream().anyMatch(q -> q.startsWith("update ") || q.contains("from categories ") && q.contains("for update")));
    }

    private void race(Callable<HttpResponse<String>> first, Callable<HttpResponse<String>> second,
                      String table, long rowId, boolean rollback, String conflict) throws Exception {
        var held = new CountDownLatch(1);
        var contested = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var once = new AtomicBoolean(true);
        var connections = ConcurrentHashMap.<Long>newKeySet();
        boolean noopFirst = "noopFirst".equals(conflict);
        if (noopFirst) {
            // At the category statement the initial no-op already owns the medicine row.
            Observer.hook = sql -> {
                if (sql.contains("from categories ") && sql.contains("for update") && once.getAndSet(false)) {
                    connections.add(db.queryForObject("select connection_id()", Long.class));
                    held.countDown();
                    await(release);
                }
            };
        }
        doAnswer(call -> {
            if (once.getAndSet(false)) {
                connections.add(db.queryForObject("select connection_id()", Long.class));
                held.countDown();
                await(release);
                if (rollback) return new AuditContextResolver.AuditContext(-1L, UUID.randomUUID());
            }
            return call.callRealMethod();
        }).when(resolver).resolveCurrentAdmin();
        var holder = pool.submit(first);
        Future<HttpResponse<String>> waiter;
        try {
            await(held);
            Observer.hook = sql -> {
                if (sql.contains("from " + table + " ") && sql.contains("for update")) {
                    connections.add(db.queryForObject("select connection_id()", Long.class));
                    var failure = assertThrows(DataAccessException.class, () -> db.queryForObject(
                            "select id from " + table + " where id=? for update nowait", Long.class, rowId));
                    assertEquals(3572, assertInstanceOf(SQLException.class, failure.getMostSpecificCause()).getErrorCode());
                    contested.countDown();
                }
            };
            waiter = pool.submit(second);
            await(contested);
            assertEquals(2, connections.size());
            assertThrows(TimeoutException.class, () -> waiter.get(200, TimeUnit.MILLISECONDS));
        } finally {
            release.countDown();
        }
        var a = holder.get(35, TimeUnit.SECONDS);
        var b = waiter.get(35, TimeUnit.SECONDS);
        if (rollback) error(a, 500, "SERVER_ERROR");
        else assertEquals(200, a.statusCode());
        if (rollback || noopFirst || conflict == null) assertEquals(200, b.statusCode());
        else error(b, 409, conflict);
    }

    @Test
    void noopHolderLeavesExpectedVersionValid() throws Exception {
        race(() -> patch(Map.of("version", 4, "price", "25")),
                () -> patch(Map.of("version", 4, "price", "35")), "medicines", id, false, "noopFirst");
        assertEquals(5L, row().get("version"));
        assertEquals("35.00", row().get("price").toString());
        assertEquals(1, count("select count(*) from audit_events where actor_id=?", actor));
    }

    @ParameterizedTest
    @ValueSource(strings = {"change", "noop", "rollback", "independent"})
    void concurrentEditors(String scenario) throws Exception {
        boolean independent = scenario.equals("independent");
        boolean rollback = scenario.equals("rollback");
        long second = independent ? seed(category.id(), true) : id;
        String price = scenario.equals("noop") ? "30" : "35";
        race(() -> patch(Map.of("version", 4, "price", "30")),
                () -> send("PATCH", "admin/medicines/" + second, Map.of("version", 4, "price", price)),
                independent ? "categories" : "medicines", independent ? category.id() : id,
                rollback, independent ? null : "VERSION_CONFLICT");
        assertEquals(5L, row().get("version"));
        assertEquals(rollback ? "35.00" : "30.00", row().get("price").toString());
        if (independent) assertEquals("35.00", medicines.findById(second).orElseThrow().price().toPlainString());
        assertEquals(independent ? 2 : 1, count("select count(*) from audit_events where actor_id=? and action='MEDICINE_PRICE_CHANGED'", actor));
    }

    @ParameterizedTest
    @ValueSource(strings = {"activate", "move", "activateCategoryFirst", "moveCategoryFirst",
            "activateRollback", "activateCategoryFirstRollback", "moveRollback", "moveCategoryFirstRollback"})
    void targetDeactivation(String scenario) throws Exception {
        boolean move = scenario.startsWith("move");
        boolean categoryFirst = scenario.contains("CategoryFirst");
        boolean rollback = scenario.endsWith("Rollback");
        if (move) {
            var source = categories.saveAndFlush(new Category("Source " + key));
            db.update("update medicines set category_id=? where id=?", source.id(), id);
        } else {
            db.update("update medicines set active=false where id=?", id);
        }
        Callable<HttpResponse<String>> edit = () -> patch(Map.of("version", 4, "active", true, "categoryId", category.id()));
        Callable<HttpResponse<String>> disable = this::deactivate;
        race(categoryFirst ? disable : edit, categoryFirst ? edit : disable, "categories", category.id(),
                rollback, "RESOURCE_CONFLICT");
        boolean edited = categoryFirst == rollback;
        assertEquals(edited, categories.findById(category.id()).orElseThrow().active());
        assertEquals(edited ? 5L : 4L, row().get("version"));
        assertEquals(edited ? 1 : 0, count("select count(*) from medicines where id=? and category_id=? and active=1", id, category.id()));
        assertEquals(1, count("select count(*) from audit_events where actor_id=? and action=?", actor,
                edited ? (move ? "MEDICINE_METADATA_UPDATED" : "MEDICINE_ACTIVATED") : "CATEGORY_DEACTIVATED"));
    }

    @Test
    void outgoingMoveLeavesSourceAvailableForDeactivationCheck() throws Exception {
        var target = categories.saveAndFlush(new Category("Target " + key));
        var held = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        doAnswer(call -> {
            held.countDown();
            await(release);
            return call.callRealMethod();
        }).when(resolver).resolveCurrentAdmin();
        var move = pool.submit(() -> patch(Map.of("version", 4, "categoryId", target.id())));
        try {
            await(held);
            error(deactivate(), 409, "RESOURCE_CONFLICT");
        } finally {
            release.countDown();
        }
        success(move.get(35, TimeUnit.SECONDS), 5, "MEDICINE_METADATA_UPDATED");
        assertEquals(200, deactivate().statusCode());
        assertEquals(target.id(), row().get("category_id"));
    }

    @Test
    void failedMedicineWriteRollsBackBeforeAudit() throws Exception {
        var before = row();
        var attempted = new AtomicBoolean();
        Observer.hook = sql -> {
            if (sql.startsWith("update medicines")) {
                attempted.set(true);
                throw new IllegalStateException("Simulated persistence failure");
            }
        };
        error(patch(Map.of("version", 4, "active", false)), 500, "SERVER_ERROR");
        assertTrue(attempted.get());
        assertEquals(before, row());
        assertEquals(0, count("select count(*) from audit_events where actor_id=?", actor));
    }
}
