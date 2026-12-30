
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

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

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
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class CartAuthorizationTest {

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

    private Identity customer;
    private Identity secondCustomer;
    private Identity admin;

    private long medicineId;

    private record Identity(long id, String token) {
    }

    @BeforeAll
    void setUp() throws Exception {

        customer = createIdentity("CUSTOMER");
        secondCustomer = createIdentity("CUSTOMER");
        admin = createIdentity("ADMIN");

        var category = categories.saveAndFlush(
                new Category(
                        "Cart-Auth-" + UUID.randomUUID()));

        var medicine = medicines.saveAndFlush(
                new Medicine(
                        category,
                        UUID.randomUUID().toString(),
                        "Cart Authorization Medicine",
                        "Synthetic",
                        "Box",
                        "Synthetic authorization fixture",
                        "internal-image-key",
                        new BigDecimal("12.30"),
                        false));

        medicineId = medicine.id();

        assertEquals(1, db.update(
                "UPDATE medicines SET stock = ? WHERE id = ?",
                20, medicineId));
    }

    private Identity createIdentity(String role)
            throws Exception {

        String email = UUID.randomUUID()
                + "@example.test";

        String password = UUID.randomUUID().toString();

        var registered = request(
                "POST",
                "/api/v1/auth/register",
                null,
                Map.of(
                        "name", "Cart Authorization Test",
                        "email", email,
                        "password", password),
                201);

        long id = registered.get("id").asLong();

        assertEquals(
                "CUSTOMER",
                registered.get("role").asString());

        if ("ADMIN".equals(role)) {

            assertEquals(1, db.update(
                    """
                    UPDATE users
                    SET role = 'ADMIN',
                        version = version + 1
                    WHERE id = ? AND email = ?
                    """,
                    id, email));
        }

        var login = request(
                "POST",
                "/api/v1/auth/login",
                null,
                Map.of(
                        "email", email,
                        "password", password),
                200);

        assertEquals(
                role,
                login.get("user")
                        .get("role").asString());

        return new Identity(
                id,
                login.get("accessToken").asString());
    }

    private JsonNode request(
            String method,
            String path,
            String token,
            Object body,
            int expectedStatus) throws Exception {

        var builder = HttpRequest.newBuilder(
                URI.create(
                        "http://127.0.0.1:"
                                + port + path));

        if (token != null) {

            builder.header(
                    "Authorization",
                    "Bearer " + token);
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

        var result = json.readTree(response.body());

        if (expectedStatus == 401) {

            assertEquals(
                    "UNAUTHORIZED",
                    result.get("code").asString());

            assertEquals(
                    java.util.List.of("Bearer"),
                    response.headers()
                            .allValues("WWW-Authenticate"));
        }

        if (expectedStatus == 403) {

            assertEquals(
                    "FORBIDDEN",
                    result.get("code").asString());

            assertTrue(
                    response.headers()
                            .allValues("WWW-Authenticate")
                            .isEmpty());
        }

        if (expectedStatus >= 400) {

            assertEquals(
                    requestIds.get(0),
                    result.get("requestId").asString());
        }

        return result;
    }

    private String cartPath(String method) {

        return switch (method) {

            case "GET" -> PATH;

            case "PUT" ->
                    PATH + "/items/" + medicineId;

            case "DELETE" ->
                    PATH + "/items/" + medicineId
                            + "?cartVersion=0";

            default -> throw new IllegalArgumentException(
                    "Unsupported method: " + method);
        };
    }

    private Object cartBody(String method) {

        if ("PUT".equals(method)) {

            return Map.of(
                    "quantity", 2,
                    "cartVersion", 0);
        }

        return null;
    }

    private long cartCount(long userId) {

        return db.queryForObject(
                """
                SELECT COUNT(*)
                FROM carts
                WHERE customer_id = ?
                """,
                Long.class,
                userId);
    }

    // UNAUTHENTICATED ACCESS

    @ParameterizedTest
    @ValueSource(strings = {"GET", "PUT", "DELETE"})
    void rejectsUnauthenticatedRequests(String method)
            throws Exception {

        request(
                method,
                cartPath(method),
                null,
                cartBody(method),
                401);
    }

    // INVALID JWT

    @ParameterizedTest
    @ValueSource(strings = {"GET", "PUT", "DELETE"})
    void rejectsInvalidBearerToken(String method)
            throws Exception {

        request(
                method,
                cartPath(method),
                "invalid-token",
                cartBody(method),
                401);
    }

    // ADMIN ACCESS

    @ParameterizedTest
    @ValueSource(strings = {"GET", "PUT", "DELETE"})
    void rejectsAdminAccess(String method)
            throws Exception {

        assertEquals(0L, cartCount(admin.id()));

        request(
                method,
                cartPath(method),
                admin.token(),
                cartBody(method),
                403);

        assertEquals(0L, cartCount(admin.id()));
    }

    // CUSTOMER ACCESS

    @Test
    void allowsCustomerToUseAllCartEndpoints()
            throws Exception {

        Identity user = createIdentity("CUSTOMER");

        var empty = request(
                "GET",
                PATH,
                user.token(),
                null,
                200);

        assertEquals(
                0L,
                empty.get("cartVersion").asLong());

        var added = request(
                "PUT",
                PATH + "/items/" + medicineId,
                user.token(),
                Map.of(
                        "quantity", 2,
                        "cartVersion", 0),
                200);

        assertEquals(
                1L,
                added.get("cartVersion").asLong());

        var removed = request(
                "DELETE",
                PATH + "/items/" + medicineId
                        + "?cartVersion=1",
                user.token(),
                null,
                200);

        assertEquals(
                2L,
                removed.get("cartVersion").asLong());

        assertTrue(removed.get("lines").isEmpty());
    }

    // CUSTOMER ISOLATION

    @Test
    void customersCannotModifyEachOthersCart()
            throws Exception {

        request(
                "GET",
                PATH,
                customer.token(),
                null,
                200);

        request(
                "GET",
                PATH,
                secondCustomer.token(),
                null,
                200);

        request(
                "PUT",
                PATH + "/items/" + medicineId,
                customer.token(),
                Map.of(
                        "quantity", 3,
                        "cartVersion", 0),
                200);

        var secondCart = request(
                "GET",
                PATH,
                secondCustomer.token(),
                null,
                200);

        assertTrue(secondCart.get("lines").isEmpty());

        request(
                "PUT",
                PATH + "/items/" + medicineId,
                secondCustomer.token(),
                Map.of(
                        "quantity", 7,
                        "cartVersion", 0),
                200);

        var firstCart = request(
                "GET",
                PATH,
                customer.token(),
                null,
                200);

        assertEquals(
                3,
                firstCart.get("lines").get(0)
                        .get("quantity").asInt());

        request(
                "DELETE",
                PATH + "/items/" + medicineId
                        + "?cartVersion=1",
                secondCustomer.token(),
                null,
                200);

        var unchanged = request(
                "GET",
                PATH,
                customer.token(),
                null,
                200);

        assertEquals(firstCart, unchanged);

        assertEquals(1L, cartCount(customer.id()));
        assertEquals(1L, cartCount(secondCustomer.id()));
    }

    // MALFORMED MEDICINE IDS

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "abc", "1.5"})
    void malformedPutIdReachesController(String id)
            throws Exception {

        var error = request(
                "PUT",
                PATH + "/items/" + id,
                customer.token(),
                Map.of(
                        "quantity", 2,
                        "cartVersion", 0),
                400);

        assertEquals(
                "INVALID_INPUT",
                error.get("code").asString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "abc", "1.5"})
    void malformedDeleteIdReachesController(String id)
            throws Exception {

        var error = request(
                "DELETE",
                PATH + "/items/" + id
                        + "?cartVersion=0",
                customer.token(),
                null,
                400);

        assertEquals(
                "INVALID_INPUT",
                error.get("code").asString());
    }

    // INACTIVE CUSTOMER

    @Test
    void rejectsInactiveCustomer()
            throws Exception {

        Identity inactive = createIdentity("CUSTOMER");

        assertEquals(1, db.update(
                """
                UPDATE users
                SET active = false
                WHERE id = ?
                """,
                inactive.id()));

        request(
                "GET",
                PATH,
                inactive.token(),
                null,
                401);

        assertEquals(0L, cartCount(inactive.id()));
    }

    // UNSUPPORTED METHODS

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PATCH", "PUT", "DELETE"})
    void deniesUnsupportedCartRootMethods(String method)
            throws Exception {

        request(
                method,
                PATH,
                customer.token(),
                null,
                403);
    }
}
