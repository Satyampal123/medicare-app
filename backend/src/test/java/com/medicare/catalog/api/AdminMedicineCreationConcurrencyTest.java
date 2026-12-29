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
        + "com.medicare.catalog.api.AdminMedicineCreationConcurrencyTest$Observer")
class AdminMedicineCreationConcurrencyTest extends MedicineCreationFixture {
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

    private void verifyState(int rows, boolean active) {
        var current = categories.findById(category.id()).orElseThrow();
        assertEquals(active, current.active());
        assertEquals(active ? 0 : 1, current.version());
        assertEquals(rows, count("select count(*) from medicines where name=?", "Product-" + key));
        assertEquals(rows, count("select count(*) from medicines m join categories c on m.category_id=c.id "
                + "where m.name=? and c.active=1 and m.active=1 and m.stock=0", "Product-" + key));
        assertEquals(rows, count("select count(*) from audit_events where actor_id=? and action='MEDICINE_CREATED'", actor));
        assertEquals(active ? 0 : 1, count("select count(*) from audit_events where actor_id=? "
                + "and action='CATEGORY_DEACTIVATED' and target_id=?", actor, category.id()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"identical", "case", "crossCategory", "different", "auditFailure"})
    void concurrentCreation(String scenario) throws Exception {
        boolean sameCategory = scenario.equals("identical") || scenario.equals("different");
        var other = sameCategory ? category : categories.saveAndFlush(new Category("Other " + key));
        String sku = "Sample-" + key;
        String second = switch (scenario) {
            case "case" -> sku.toUpperCase(Locale.ROOT);
            case "different" -> "Other-" + key;
            default -> sku;
        };
        // Across categories both transactions must reach INSERT. On the same category synchronize
        // before SELECT FOR UPDATE since only one transaction can proceed past that point.
        var ready = new CountDownLatch(2);
        var connections = ConcurrentHashMap.<Long>newKeySet();
        Observer.hook = sql -> {
            if (sameCategory ? sql.contains("from categories ") && sql.contains("for update")
                    : sql.contains("insert into medicines ")) {
                connections.add(db.queryForObject("select connection_id()", Long.class));
                ready.countDown();
                await(ready);
            }
        };
        boolean failAudit = scenario.equals("auditFailure");
        if (failAudit) {
            var first = new AtomicBoolean(true);
            doAnswer(call -> first.getAndSet(false)
                    ? new AuditContextResolver.AuditContext(-1L, UUID.randomUUID()) : call.callRealMethod())
                    .when(resolver).resolveCurrentAdmin();
        }
        var a = pool.submit(() -> create(fields(category.id(), sku)));
        var b = pool.submit(() -> create(fields(other.id(), second)));
        var responses = new ArrayList<>(List.of(a.get(35, TimeUnit.SECONDS), b.get(35, TimeUnit.SECONDS)));
        assertEquals(2, connections.size());
        responses.sort(Comparator.comparingInt(HttpResponse::statusCode));
        created(responses.get(0));
        if (scenario.equals("different")) created(responses.get(1));
        else if (failAudit) error(responses.get(1), 500, "SERVER_ERROR");
        else error(responses.get(1), 409, "RESOURCE_CONFLICT");
        verifyState(scenario.equals("different") ? 2 : 1, true);
        assertEquals(0, categories.findById(other.id()).orElseThrow().version());
    }

    @ParameterizedTest
    @ValueSource(strings = {"creationFirst", "deactivationFirst", "creationRollback"})
    void serializesWithDeactivation(String scenario) throws Exception {
        boolean patchFirst = scenario.equals("deactivationFirst");
        boolean rollback = scenario.equals("creationRollback");
        var held = new CountDownLatch(1);
        var contested = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var first = new AtomicBoolean(true);
        // Both paths resolve the actor after flushing and before transaction completion.
        doAnswer(call -> {
            if (first.getAndSet(false)) {
                held.countDown();
                await(release);
                if (rollback) return new AuditContextResolver.AuditContext(-1L, UUID.randomUUID());
            }
            return call.callRealMethod();
        }).when(resolver).resolveCurrentAdmin();
        Callable<HttpResponse<String>> post = () -> create(fields(category.id(), key));
        Callable<HttpResponse<String>> patch = this::deactivate;
        var holder = pool.submit(patchFirst ? patch : post);
        await(held);
        Future<HttpResponse<String>> waiter;
        try {
            Observer.hook = sql -> {
                if (sql.contains("from categories ") && sql.contains("for update")) {
                    // Probe from the waiting transaction just before Hibernate issues its blocking read.
                    var failure = assertThrows(DataAccessException.class, () -> db.queryForObject(
                            "select id from categories where id=? for update nowait", Long.class, category.id()));
                    assertEquals(3572, assertInstanceOf(SQLException.class, failure.getMostSpecificCause()).getErrorCode());
                    contested.countDown();
                }
            };
            waiter = pool.submit(patchFirst ? post : patch);
            await(contested);
            assertThrows(TimeoutException.class, () -> waiter.get(200, TimeUnit.MILLISECONDS));
        } finally {
            release.countDown();
        }
        var one = holder.get(35, TimeUnit.SECONDS);
        var two = waiter.get(35, TimeUnit.SECONDS);
        if (patchFirst) assertEquals(200, one.statusCode());
        else if (rollback) error(one, 500, "SERVER_ERROR");
        else created(one);
        if (rollback) assertEquals(200, two.statusCode());
        else error(two, 409, "RESOURCE_CONFLICT");
        boolean committed = !patchFirst && !rollback;
        verifyState(committed ? 1 : 0, committed);
    }
}
