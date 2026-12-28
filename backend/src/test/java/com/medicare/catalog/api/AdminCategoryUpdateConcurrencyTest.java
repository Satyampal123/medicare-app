package com.medicare.catalog.api;

import static org.junit.jupiter.api.Assertions.*;

import com.medicare.catalog.domain.Category;
import com.medicare.catalog.domain.Medicine;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@TestPropertySource(properties = "spring.jpa.properties.hibernate.session_factory.statement_inspector="
        + "com.medicare.catalog.api.AdminCategoryUpdateConcurrencyTest$SqlObserver")
class AdminCategoryUpdateConcurrencyTest extends CategoryUpdateFixture {
    @Autowired PlatformTransactionManager transactions;
    private final ExecutorService pool = Executors.newFixedThreadPool(2);

    // Observe only this test context. Never change the SQL sent to MySQL.
    public static class SqlObserver implements StatementInspector {
        static volatile Consumer<String> hook = sql -> {};
        @Override public String inspect(String sql) {
            hook.accept(sql.toLowerCase(Locale.ROOT));
            return sql;
        }
    }

    @AfterEach
    void cleanup() throws InterruptedException {
        SqlObserver.hook = sql -> {};
        pool.shutdownNow();
        assertTrue(pool.awaitTermination(30, TimeUnit.SECONDS));
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) throw new AssertionError("Synchronization timeout");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError(e);
        }
    }

    @Test
    void competingVersions() throws Exception {
        var c = category();
        race(c, c, "First " + c.name(), "Second " + c.name(), "VERSION_CONFLICT");
    }

    @Test
    void competingUniqueNames() throws Exception {
        String name = "Unique " + UUID.randomUUID();
        race(category(), category(), name, " " + name + " ", "RESOURCE_CONFLICT");
        assertEquals(1, db.queryForObject("select count(*) from categories where name=?", Integer.class, name));
    }

    private void race(Category a, Category b, String first, String second, String code) throws Exception {
        // Both transactions have loaded and validated their versions before either UPDATE executes.
        var ready = new CountDownLatch(2);
        SqlObserver.hook = sql -> {
            if (sql.contains("update categories ")) {
                ready.countDown();
                await(ready);
            }
        };
        var left = pool.submit(() -> patch(a.id(), Map.of("name", first, "version", a.version())));
        var right = pool.submit(() -> patch(b.id(), Map.of("name", second, "version", b.version())));
        var one = left.get(30, TimeUnit.SECONDS);
        var two = right.get(30, TimeUnit.SECONDS);
        assertEquals(0, ready.getCount());
        boolean won = one.statusCode() == 200;
        error(won ? two : one, 409, code);
        verify(won ? one : two, won ? a : b, (won ? first : second).strip(), true, "CATEGORY_RENAMED");
        if (!a.id().equals(b.id())) unchanged(won ? b : a);
    }

    private Future<HttpResponse<String>> deactivate(Category c) {
        return pool.submit(() -> patch(c.id(), Map.of("active", false, "version", c.version())));
    }

    // Test-only participant in the future medicine writer protocol. Lock medicine before category.
    private boolean activate(Medicine m, Category c) {
        var medicine = medicines.findByIdForUpdate(m.id()).orElseThrow();
        var category = categories.findByIdForUpdate(c.id()).orElseThrow();
        if (!category.active()) return false;
        medicine.activate();
        medicines.flush();
        return true;
    }

    @Test
    void seesMedicineCommittedWhileDeactivationIsInProgress() throws Exception {
        var c = category();
        var m = medicine(c, false);
        var held = new CountDownLatch(1);
        var locking = new CountDownLatch(1);
        var isolation = new AtomicInteger();
        var writer = pool.submit(() -> new TransactionTemplate(transactions).execute(status -> {
            assertTrue(activate(m, c));
            held.countDown();
            await(locking);
            return true;
        }));
        await(held);
        SqlObserver.hook = sql -> {
            if (sql.contains("from categories ") && sql.contains("for update")) {
                isolation.set(db.execute((ConnectionCallback<Integer>) Connection::getTransactionIsolation));
                // Establish a pre-commit read on the actual PATCH transaction.
                assertEquals(0, db.queryForObject("select active+0 from medicines where id=?", Integer.class, m.id()));
                locking.countDown();
            }
        };
        var response = deactivate(c);
        assertTrue(writer.get(20, TimeUnit.SECONDS));
        error(response.get(30, TimeUnit.SECONDS), 409, "RESOURCE_CONFLICT");
        assertEquals(Connection.TRANSACTION_READ_COMMITTED, isolation.get());
        assertTrue(medicines.findById(m.id()).orElseThrow().active());
        unchanged(c);
    }

    @Test
    void categoryLockSerializesLaterMedicineActivation() throws Exception {
        var c = category();
        var m = medicine(c, false);
        var checking = new CountDownLatch(1);
        var attempted = new CountDownLatch(1);
        SqlObserver.hook = sql -> {
            if (sql.contains("from medicines ") && !sql.contains("for update")) {
                checking.countDown();
                await(attempted);
            }
        };
        var response = deactivate(c);
        await(checking);
        var writer = pool.submit(() -> new TransactionTemplate(transactions).execute(status -> {
            medicines.findByIdForUpdate(m.id()).orElseThrow();
            try {
                db.queryForObject("select id from categories where id=? for update nowait", Long.class, c.id());
                fail("Deactivation did not hold the category lock");
            } catch (org.springframework.dao.DataAccessException ex) {
                var cause = assertInstanceOf(java.sql.SQLException.class, ex.getMostSpecificCause());
                assertEquals(3572, cause.getErrorCode());
            } finally {
                attempted.countDown();
            }
            return activate(m, c);
        }));
        verify(response.get(30, TimeUnit.SECONDS), c, c.name(), false, "CATEGORY_DEACTIVATED");
        assertFalse(writer.get(20, TimeUnit.SECONDS));
        assertFalse(medicines.findById(m.id()).orElseThrow().active());
    }
}
