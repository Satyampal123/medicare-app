
package com.medicare.cart.application;

import com.medicare.catalog.domain.Category;
import com.medicare.catalog.domain.Medicine;
import com.medicare.catalog.persistence.CategoryRepository;
import com.medicare.catalog.persistence.MedicineRepository;
import com.medicare.support.IsolatedMySqlInitializer;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "server.address=127.0.0.1",
                "spring.datasource.url=${TEST_DB_URL}",
                "spring.datasource.username=${TEST_DB_USERNAME}",
                "spring.datasource.password=${TEST_DB_PASSWORD}",
                "medicare.jwt.secret=${TEST_JWT_SECRET}"
        }
)
@ContextConfiguration(
        initializers = IsolatedMySqlInitializer.class
)
class CartConcurrencyTest {

    private static final String PATH = "/api/v1/cart";

    @Value("${local.server.port}")
    private int port;

    @Autowired
    private JdbcTemplate db;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private CategoryRepository categories;

    @Autowired
    private MedicineRepository medicines;

    private final HttpClient http =
            HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(10))
                    .build();

    private long customerId;
    private long medicineId;
    private String token;

    @BeforeEach
    void setUp() throws Exception {

        String email = UUID.randomUUID()
                + "@example.test";

        String password = UUID.randomUUID().toString();

        var registered = send(
                "POST",
                "/api/v1/auth/register",
                null,
                Map.of(
                        "name", "Cart Concurrency Test",
                        "email", email,
                        "password", password));

        assertEquals(201, registered.statusCode());

        customerId = body(registered)
                .get("id").asLong();

        var login = send(
                "POST",
                "/api/v1/auth/login",
                null,
                Map.of(
                        "email", email,
                        "password", password));

        assertEquals(200, login.statusCode());

        token = body(login)
                .get("accessToken").asString();

        assertFalse(token.isBlank());

        var category = categories.saveAndFlush(
                new Category(
                        "Cart-Concurrency-" + UUID.randomUUID()));

        var medicine = medicines.saveAndFlush(
                new Medicine(
                        category,
                        UUID.randomUUID().toString(),
                        "Concurrency Test Medicine",
                        "Synthetic",
                        "Box",
                        "Synthetic concurrency fixture",
                        "internal-image-key",
                        new BigDecimal("12.30"),
                        false));

        medicineId = medicine.id();

        assertEquals(1, db.update(
                "UPDATE medicines SET stock = ? WHERE id = ?",
                20, medicineId));
    }

    private HttpResponse<String> send(
            String method,
            String path,
            String accessToken,
            Object requestBody) throws Exception {

        var builder = HttpRequest.newBuilder(
                        URI.create(
                                "http://127.0.0.1:"
                                        + port + path))
                .timeout(Duration.ofSeconds(20));

        if (accessToken != null) {

            builder.header(
                    "Authorization",
                    "Bearer " + accessToken);
        }

        if (requestBody != null) {

            builder.header(
                    "Content-Type",
                    "application/json");

            builder.method(
                    method,
                    HttpRequest.BodyPublishers.ofString(
                            json.writeValueAsString(requestBody)));

        } else {

            builder.method(
                    method,
                    HttpRequest.BodyPublishers.noBody());
        }

        return http.send(
                builder.build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode body(HttpResponse<String> response)
            throws Exception {

        return json.readTree(response.body());
    }

    private HttpResponse<String> getCart()
            throws Exception {

        return send("GET", PATH, token, null);
    }

    private HttpResponse<String> putItem(
            int quantity,
            long version) throws Exception {

        return send(
                "PUT",
                PATH + "/items/" + medicineId,
                token,
                Map.of(
                        "quantity", quantity,
                        "cartVersion", version));
    }

    private HttpResponse<String> deleteItem(long version)
            throws Exception {

        return send(
                "DELETE",
                PATH + "/items/" + medicineId
                        + "?cartVersion=" + version,
                token,
                null);
    }

    private long cartCount() {

        return db.queryForObject(
                """
                SELECT COUNT(*)
                FROM carts
                WHERE customer_id = ?
                """,
                Long.class,
                customerId);
    }

    private long databaseVersion() {

        return db.queryForObject(
                """
                SELECT version
                FROM carts
                WHERE customer_id = ?
                """,
                Long.class,
                customerId);
    }

    private long itemCount() {

        return db.queryForObject(
                """
                SELECT COUNT(*)
                FROM cart_items ci
                JOIN carts c ON c.id = ci.cart_id
                WHERE c.customer_id = ?
                """,
                Long.class,
                customerId);
    }

    private int databaseQuantity() {

        return db.queryForObject(
                """
                SELECT ci.quantity
                FROM cart_items ci
                JOIN carts c ON c.id = ci.cart_id
                WHERE c.customer_id = ?
                  AND ci.medicine_id = ?
                """,
                Integer.class,
                customerId,
                medicineId);
    }

    private List<HttpResponse<String>> race(
            Callable<HttpResponse<String>> first,
            Callable<HttpResponse<String>> second)
            throws Exception {

        ExecutorService executor =
                Executors.newFixedThreadPool(2);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try {

            Future<HttpResponse<String>> a =
                    executor.submit(() -> {

                        ready.countDown();

                        if (!start.await(10, TimeUnit.SECONDS)) {
                            throw new TimeoutException(
                                    "Start signal timed out");
                        }

                        return first.call();
                    });

            Future<HttpResponse<String>> b =
                    executor.submit(() -> {

                        ready.countDown();

                        if (!start.await(10, TimeUnit.SECONDS)) {
                            throw new TimeoutException(
                                    "Start signal timed out");
                        }

                        return second.call();
                    });

            assertTrue(
                    ready.await(10, TimeUnit.SECONDS));

            start.countDown();

            return List.of(
                    a.get(30, TimeUnit.SECONDS),
                    b.get(30, TimeUnit.SECONDS));

        } finally {

            start.countDown();
            executor.shutdownNow();

            assertTrue(
                    executor.awaitTermination(
                            25, TimeUnit.SECONDS),
                    "Concurrent workers did not terminate");
        }
    }

    private HttpResponse<String> assertOneWinner(
            List<HttpResponse<String>> responses)
            throws Exception {

        var statuses = responses.stream()
                .map(HttpResponse::statusCode)
                .sorted()
                .toList();

        assertEquals(List.of(200, 409), statuses);

        var conflict = responses.stream()
                .filter(r -> r.statusCode() == 409)
                .findFirst()
                .orElseThrow();

        assertEquals(
                "VERSION_CONFLICT",
                body(conflict).get("code").asString());

        return responses.stream()
                .filter(r -> r.statusCode() == 200)
                .findFirst()
                .orElseThrow();
    }

    // CONCURRENT FIRST CART CREATION

    @Test
    void concurrentFirstGetCreatesOnlyOneCart()
            throws Exception {

        assertEquals(0L, cartCount());

        var responses = race(
                this::getCart,
                this::getCart);

        for (var response : responses) {

            assertEquals(200, response.statusCode());

            assertEquals(
                    0L,
                    body(response)
                            .get("cartVersion").asLong());

            assertTrue(
                    body(response)
                            .get("lines").isEmpty());
        }

        assertEquals(1L, cartCount());
        assertEquals(0L, databaseVersion());
        assertEquals(0L, itemCount());
    }

    // CONCURRENT FIRST PUT

    @Test
    void concurrentFirstPutCreatesOneCartAndOneItem()
            throws Exception {

        assertEquals(0L, cartCount());

        var responses = race(
                () -> putItem(2, 0L),
                () -> putItem(5, 0L));

        var winner = assertOneWinner(responses);

        assertEquals(1L, cartCount());
        assertEquals(1L, itemCount());
        assertEquals(1L, databaseVersion());

        assertEquals(
                1L,
                body(winner)
                        .get("cartVersion").asLong());

        int quantity = body(winner)
                .get("lines").get(0)
                .get("quantity").asInt();

        assertTrue(quantity == 2 || quantity == 5);
        assertEquals(quantity, databaseQuantity());
    }

    // CONCURRENT QUANTITY UPDATES

    @Test
    void concurrentUpdatesWithSameVersionHaveOneWinner()
            throws Exception {

        assertEquals(200, getCart().statusCode());
        assertEquals(200, putItem(1, 0L).statusCode());

        var responses = race(
                () -> putItem(3, 1L),
                () -> putItem(7, 1L));

        var winner = assertOneWinner(responses);

        assertEquals(2L, databaseVersion());
        assertEquals(1L, itemCount());

        assertEquals(
                2L,
                body(winner)
                        .get("cartVersion").asLong());

        int quantity = body(winner)
                .get("lines").get(0)
                .get("quantity").asInt();

        assertTrue(quantity == 3 || quantity == 7);
        assertEquals(quantity, databaseQuantity());
    }

    // CONCURRENT DELETE

    @Test
    void concurrentDeletesWithSameVersionHaveOneWinner()
            throws Exception {

        assertEquals(200, getCart().statusCode());
        assertEquals(200, putItem(2, 0L).statusCode());

        var responses = race(
                () -> deleteItem(1L),
                () -> deleteItem(1L));

        var winner = assertOneWinner(responses);

        assertEquals(2L, databaseVersion());
        assertEquals(0L, itemCount());

        assertEquals(
                2L,
                body(winner)
                        .get("cartVersion").asLong());

        assertTrue(
                body(winner).get("lines").isEmpty());
    }

    // CONCURRENT PUT AND DELETE

    @Test
    void concurrentPutAndDeleteHaveOneWinner()
            throws Exception {

        assertEquals(200, getCart().statusCode());
        assertEquals(200, putItem(2, 0L).statusCode());

        var responses = race(
                () -> putItem(8, 1L),
                () -> deleteItem(1L));

        var winner = assertOneWinner(responses);

        assertEquals(2L, databaseVersion());

        var quote = body(winner);

        assertEquals(
                2L,
                quote.get("cartVersion").asLong());

        if (quote.get("lines").isEmpty()) {

            assertEquals(0L, itemCount());

        } else {

            assertEquals(1L, itemCount());
            assertEquals(8, databaseQuantity());

            assertEquals(
                    8,
                    quote.get("lines").get(0)
                            .get("quantity").asInt());
        }

        var finalCart = getCart();

        assertEquals(200, finalCart.statusCode());
        assertEquals(quote, body(finalCart));
    }

    // CONCURRENT IDENTICAL QUANTITY

    @Test
    void concurrentIdenticalQuantityRequestsAreNoOps()
            throws Exception {

        assertEquals(200, getCart().statusCode());
        assertEquals(200, putItem(3, 0L).statusCode());

        var responses = race(
                () -> putItem(3, 1L),
                () -> putItem(3, 1L));

        for (var response : responses) {

            assertEquals(200, response.statusCode());

            assertEquals(
                    1L,
                    body(response)
                            .get("cartVersion").asLong());
        }

        assertEquals(1L, databaseVersion());
        assertEquals(1L, itemCount());
        assertEquals(3, databaseQuantity());
    }
}
