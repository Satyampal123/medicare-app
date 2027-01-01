
package com.medicare.cart.api;

import com.medicare.catalog.domain.Category;
import com.medicare.catalog.domain.Medicine;
import com.medicare.catalog.persistence.CategoryRepository;
import com.medicare.catalog.persistence.MedicineRepository;
import com.medicare.support.IsolatedMySqlInitializer;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.*;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.JsonNode;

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
class CartIntegrationTest {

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
            HttpClient.newHttpClient();

    private String token;
    private long customerId;
    private long medicineId;

    @BeforeEach
    void setUp() throws Exception {

        String email = UUID.randomUUID()
                + "@example.test";

        String password = UUID.randomUUID().toString();

        var registered = request(
                "POST",
                "/api/v1/auth/register",
                null,
                Map.of(
                        "name", "Cart Test Customer",
                        "email", email,
                        "password", password),
                201);

        customerId = registered.get("id").asLong();

        assertEquals(
                "CUSTOMER",
                registered.get("role").asString());

        var login = request(
                "POST",
                "/api/v1/auth/login",
                null,
                Map.of(
                        "email", email,
                        "password", password),
                200);

        token = login.get("accessToken").asString();

        assertFalse(token.isBlank());

        var category = categories.saveAndFlush(
                new Category(
                        "Cart-" + UUID.randomUUID()));

        var medicine = medicines.saveAndFlush(
                new Medicine(
                        category,
                        UUID.randomUUID().toString(),
                        "Cart Test Medicine",
                        "Synthetic",
                        "10 tablets",
                        "Synthetic test description",
                        "internal-image-key",
                        new BigDecimal("12.30"),
                        false));

        medicineId = medicine.id();

        // Synthetic fixture in isolated test database only.
        assertEquals(1, db.update(
                "UPDATE medicines SET stock = ? WHERE id = ?",
                20, medicineId));
    }

    private JsonNode request(
            String method,
            String path,
            String accessToken,
            Object body,
            int expectedStatus) throws Exception {

        var builder = HttpRequest.newBuilder(
                URI.create(
                        "http://127.0.0.1:"
                                + port + path));

        if (accessToken != null) {
            builder.header(
                    "Authorization",
                    "Bearer " + accessToken);
        }

        if (body != null) {

            builder.header(
                    "Content-Type",
                    "application/json");

            builder.method(
                    method,
                    HttpRequest.BodyPublishers.ofString(
                            json.writeValueAsString(body)));

        } else {

            builder.method(
                    method,
                    HttpRequest.BodyPublishers.noBody());
        }

        var response = http.send(
                builder.build(),
                HttpResponse.BodyHandlers.ofString());

        assertEquals(
                expectedStatus,
                response.statusCode(),
                method + " " + path);

        var requestIds = response.headers()
                .allValues("X-Request-ID");

        assertEquals(1, requestIds.size());

        assertEquals(
                4,
                UUID.fromString(requestIds.get(0))
                        .version());

        return json.readTree(response.body());
    }

    private JsonNode getCart() throws Exception {

        return request(
                "GET", PATH, token, null, 200);
    }

    private JsonNode putItem(
            int quantity,
            long version,
            int expectedStatus) throws Exception {

        return request(
                "PUT",
                PATH + "/items/" + medicineId,
                token,
                Map.of(
                        "quantity", quantity,
                        "cartVersion", version),
                expectedStatus);
    }

    private JsonNode deleteItem(
            long id,
            long version,
            int expectedStatus) throws Exception {

        return request(
                "DELETE",
                PATH + "/items/" + id
                        + "?cartVersion=" + version,
                token,
                null,
                expectedStatus);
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

    private void assertVersion(
            long expected,
            JsonNode response) {

        assertEquals(
                expected,
                response.get("cartVersion").asLong());

        assertEquals(expected, databaseVersion());
    }

    // DATABASE TABLE VERIFICATION

    @Test
    void cartTablesExist() {

        assertNotNull(db.queryForObject(
                "SELECT COUNT(*) FROM carts",
                Long.class));

        assertNotNull(db.queryForObject(
                "SELECT COUNT(*) FROM cart_items",
                Long.class));
    }

    // CART CREATION

    @Test
    void createsAndReusesEmptyCart() throws Exception {

        assertEquals(0L, cartCount());

        var first = getCart();

        assertVersion(0L, first);
        assertEquals(1L, cartCount());
        assertEquals(0L, itemCount());

        assertEquals(
                "0.00",
                first.get("total").asString());

        assertFalse(
                first.get("canCheckout").asBoolean());

        var second = getCart();

        assertVersion(0L, second);
        assertEquals(first, second);
        assertEquals(1L, cartCount());
    }

    // ADD MEDICINE

    @Test
    void persistsAddedMedicine() throws Exception {

        getCart();

        var response = putItem(2, 0L, 200);

        assertVersion(1L, response);

        assertEquals(1L, itemCount());
        assertEquals(2, databaseQuantity());

        assertEquals(
                "24.60",
                response.get("total").asString());

        assertTrue(
                response.get("canCheckout").asBoolean());

        assertEquals(response, getCart());
    }

    // UPDATE QUANTITY

    @Test
    void updatesQuantityAndIncrementsVersionOnce()
            throws Exception {

        getCart();
        putItem(2, 0L, 200);

        var response = putItem(5, 1L, 200);

        assertVersion(2L, response);
        assertEquals(1L, itemCount());
        assertEquals(5, databaseQuantity());

        assertEquals(
                "61.50",
                response.get("total").asString());
    }

    // IDENTICAL QUANTITY

    @Test
    void identicalQuantityDoesNotChangeVersion()
            throws Exception {

        getCart();

        var first = putItem(3, 0L, 200);
        var second = putItem(3, 1L, 200);

        assertVersion(1L, second);

        assertEquals(first, second);
        assertEquals(3, databaseQuantity());
        assertEquals(1L, itemCount());
    }

    // REMOVE EXISTING ITEM

    @Test
    void removesExistingMedicine()
            throws Exception {

        getCart();
        putItem(2, 0L, 200);

        var response = deleteItem(
                medicineId, 1L, 200);

        assertVersion(2L, response);
        assertEquals(0L, itemCount());

        assertTrue(response.get("lines").isEmpty());

        assertEquals(
                "0.00",
                response.get("total").asString());

        assertFalse(
                response.get("canCheckout").asBoolean());
    }

    // REMOVE NONEXISTENT ITEM

    @Test
    void removingMissingItemDoesNotChangeVersion()
            throws Exception {

        getCart();

        var first = putItem(2, 0L, 200);

        var second = deleteItem(
                Long.MAX_VALUE, 1L, 200);

        assertVersion(1L, second);

        assertEquals(first, second);
        assertEquals(1L, itemCount());
        assertEquals(2, databaseQuantity());
    }

    // STALE PUT VERSION

    @Test
    void stalePutLeavesDatabaseUnchanged()
            throws Exception {

        getCart();
        putItem(2, 0L, 200);

        var error = putItem(5, 0L, 409);

        assertEquals(
                "VERSION_CONFLICT",
                error.get("code").asString());

        assertEquals(1L, databaseVersion());
        assertEquals(2, databaseQuantity());
        assertEquals(1L, itemCount());
    }

    // STALE DELETE VERSION

    @Test
    void staleDeleteLeavesDatabaseUnchanged()
            throws Exception {

        getCart();
        putItem(2, 0L, 200);

        var error = deleteItem(
                medicineId, 0L, 409);

        assertEquals(
                "VERSION_CONFLICT",
                error.get("code").asString());

        assertEquals(1L, databaseVersion());
        assertEquals(1L, itemCount());
        assertEquals(2, databaseQuantity());
    }

    // TRANSACTION ROLLBACK

    @Test
    void failedFirstPutRollsBackCartCreation()
            throws Exception {

        assertEquals(0L, cartCount());

        assertFalse(
                medicines.existsById(Long.MAX_VALUE));

        var error = request(
                "PUT",
                PATH + "/items/" + Long.MAX_VALUE,
                token,
                Map.of(
                        "quantity", 2,
                        "cartVersion", 0),
                404);

        assertEquals(
                "RESOURCE_NOT_FOUND",
                error.get("code").asString());

        assertEquals(0L, cartCount());
        assertEquals(0L, itemCount());
    }

    // CURRENT MEDICINE PRICE

    @Test
    void quoteUsesCurrentPrice()
            throws Exception {

        getCart();
        putItem(2, 0L, 200);

        assertEquals(1, db.update(
                "UPDATE medicines SET price = ? WHERE id = ?",
                new BigDecimal("15.50"),
                medicineId));

        var response = getCart();

        assertVersion(1L, response);

        assertEquals(
                "31.00",
                response.get("total").asString());
    }

    // STOCK AVAILABILITY

    @Test
    void insufficientStockPreventsCheckout()
            throws Exception {

        getCart();
        putItem(5, 0L, 200);

        assertEquals(1, db.update(
                "UPDATE medicines SET stock = ? WHERE id = ?",
                2, medicineId));

        var response = getCart();

        assertVersion(1L, response);

        assertFalse(
                response.get("canCheckout").asBoolean());

        assertFalse(
                response.get("lines").get(0)
                        .get("available").asBoolean());

        assertEquals(
                "UNAVAILABLE",
                response.get("issues").get(0)
                        .get("code").asString());
    }

    // CART MUST NOT RESERVE STOCK

    @Test
    void cartChangesDoNotReserveStock()
            throws Exception {

        int before = db.queryForObject(
                "SELECT stock FROM medicines WHERE id = ?",
                Integer.class,
                medicineId);

        getCart();
        putItem(5, 0L, 200);
        putItem(3, 1L, 200);
        deleteItem(medicineId, 2L, 200);

        int after = db.queryForObject(
                "SELECT stock FROM medicines WHERE id = ?",
                Integer.class,
                medicineId);

        assertEquals(before, after);
    }
}
