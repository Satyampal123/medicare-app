package com.medicare.catalog.api;

import static org.junit.jupiter.api.Assertions.*;

import java.net.http.HttpResponse;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;

class AdminCategoryCreationConcurrencyTest extends CategoryCreationFixture {
    @Test
    void simultaneousRequestsCommitOneCategoryAndOneAudit() throws Exception {
        String name = "Concurrent " + UUID.randomUUID();
        var start = new CyclicBarrier(2);
        var pool = Executors.newFixedThreadPool(2);
        try {
            Callable<HttpResponse<String>> create = () -> {
                start.await(10, TimeUnit.SECONDS);
                return post(Map.of("name", name));
            };
            var first = pool.submit(create);
            var second = pool.submit(create);
            var responses = List.of(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS));
            assertEquals(List.of(201, 409), responses.stream().map(HttpResponse::statusCode).sorted().toList());
            var success = responses.stream().filter(r -> r.statusCode() == 201).findFirst().orElseThrow();
            long id = verifyCreated(success, name);
            assertEquals(1, db.queryForObject("select count(*) from categories where name=?", Integer.class, name));
            assertEquals(1, db.queryForObject(
                    "select count(*) from audit_events where target_type='CATEGORY' and target_id=?",
                    Integer.class, id));
        } finally {
            pool.shutdownNow();
            assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));
        }
    }
}
