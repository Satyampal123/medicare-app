package com.medicare.security;

import com.medicare.support.IsolatedMySqlInitializer;
import java.net.URI;
import java.net.http.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.context.annotation.Import;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.ObjectMapper;
import static org.junit.jupiter.api.Assertions.*;
import com.medicare.catalog.domain.Category;
import com.medicare.catalog.domain.Medicine;
import com.medicare.catalog.persistence.CategoryRepository;
import com.medicare.catalog.persistence.MedicineRepository;
import java.math.BigDecimal;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "server.address=127.0.0.1",
    "spring.datasource.url=${TEST_DB_URL}",
    "spring.datasource.username=${TEST_DB_USERNAME}",
    "spring.datasource.password=${TEST_DB_PASSWORD}",
    "medicare.jwt.secret=${TEST_JWT_SECRET}"
})
@ContextConfiguration(initializers = IsolatedMySqlInitializer.class)
@Import(CatalogAuthorizationTest.Probe.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class CatalogAuthorizationTest {
    @Value("${local.server.port}") int port;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    @Autowired CategoryRepository categories;
    @Autowired MedicineRepository medicines;
    private final HttpClient http = HttpClient.newHttpClient();
    private String customer;
    private String admin;
    private long activeMedicineId;
    private long inactiveMedicineId;
    private long missingMedicineId;

    // Deliberately accept even the forbidden methods and paths to expose a missed security rule.
    @TestComponent
    @RestController
    @RequestMapping("/api/v1")
    static class Probe {
        @RequestMapping({"/categories", "/medicines", "/medicines/", "/medicines/{id}",
            "/medicines/{id}/", "/medicines/{id}/{extra}", "/admin/categories",
            "/admin/categories/{id}", "/admin/medicines", "/admin/medicines/{id}",
            "/admin/medicines/{id}/adjustments", "/admin/medicines/{id}/movements", "/admin/unlisted",
            "/categories/", "/categories/{id}", "/medicines-extra", "/Medicines",
            "/admin/categories/", "/admin/medicines/", "/admin/medicines/{id}/",
            "/admin/medicines/{id}/adjustments/", "/admin/medicines/{id}/movements/",
            "/admin/medicines/{id}/adjustments/{extra}", "/admin/medicines/{id}/movements/{extra}",
            "/admin/medicines/{id}/adjustment", "/admin/medicines/{id}/movement",
            "/admin/categories/{id}/extra", "/admin/medicines-extra", "/admin-extra/categories"})
        ResponseEntity<Void> reached() {
            return ResponseEntity.noContent().header("X-Catalog-Probe", "reached").build();
        }
    }

    @BeforeAll
    void identities() throws Exception {
        customer = login("CUSTOMER");
        admin = login("ADMIN");

        var category = categories.saveAndFlush(
                new Category("Authorization-" + UUID.randomUUID())
        );

        var active = medicines.saveAndFlush(
                new Medicine(
                        category,
                        UUID.randomUUID().toString(),
                        "Authorization Active Medicine",
                        "Synthetic",
                        "Box",
                        "Authorization test description",
                        "internal-image-key",
                        new BigDecimal("12.30"),
                        false
                )
        );

        var inactive = new Medicine(
                category,
                UUID.randomUUID().toString(),
                "Authorization Inactive Medicine",
                "Synthetic",
                "Box",
                "Inactive test description",
                "internal-image-key",
                new BigDecimal("12.30"),
                false
        );

        inactive.deactivate();

        inactive = medicines.saveAndFlush(inactive);

        activeMedicineId = active.id();
        inactiveMedicineId = inactive.id();

        missingMedicineId = Long.MAX_VALUE;

        assertFalse(medicines.existsById(missingMedicineId));
    }

    private String login(String role) throws Exception {
        String email = UUID.randomUUID() + "@example.test";
        String password = UUID.randomUUID().toString();
        var user = json.readTree(post("auth/register",
                Map.of("name", "Test", "email", email, "password", password), 201));
        assertEquals("CUSTOMER", user.get("role").asString());
        if ("ADMIN".equals(role)) {
            assertEquals(1, db.update("update users set role='ADMIN', version=version+1 where id=? and email=?",
                    user.get("id").asLong(), email));
        }
        var access = json.readTree(post("auth/login", Map.of("email", email, "password", password), 200));
        assertEquals(role, access.get("user").get("role").asString());
        return access.get("accessToken").asString();
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/" + path));
    }

    private String post(String path, Map<String, String> data, int expected) throws Exception {
        var response = http.send(request(path).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(data))).build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(expected, response.statusCode(), path);
        return response.body();
    }

    @ParameterizedTest
    @ValueSource(strings = {"categories", "medicines"})
    void publicRead(String path) throws Exception {
        check("GET", path, null, 200);
        check("GET", path, customer, 200);
        check("GET", path, admin, 200);
    }

    @Test
    void publicMedicineDetail() throws Exception {
        String path = "medicines/" + activeMedicineId;

        check("GET", path, null, 200);
        check("GET", path, customer, 200);
        check("GET", path, admin, 200);
    }

    @Test
    void inactiveAndMissingMedicineDetails() throws Exception {
        for (long id : new long[]{inactiveMedicineId, missingMedicineId}) {
            String path = "medicines/" + id;

            check("GET", path, null, 404);
            check("GET", path, customer, 404);
            check("GET", path, admin, 404);
        }
    }

    @ParameterizedTest
    @CsvSource({
        "GET, admin/categories", "POST, admin/categories", "PATCH, admin/categories/123",
        "GET, admin/medicines", "POST, admin/medicines", "PATCH, admin/medicines/123",
        "POST, admin/medicines/123/adjustments", "GET, admin/medicines/123/movements"
    })
    void adminOnly(String method, String path) throws Exception {
        check(method, path, null, 401);
        check(method, path, "invalid", 401);
        check(method, path, customer, 403);
        check(method, path, admin, 204);
        if (method.equals("POST") || method.equals("PATCH")) {
            checkWithBody(method, path, 204);
        }
    }

    @ParameterizedTest
    @CsvSource({
            "GET, medicines/-1",
        "GET, medicines/abc", "GET, medicines/123/extra", "GET, medicines/123/anything",
        "GET, medicines/", "GET, medicines/123/", "POST, medicines", "PUT, medicines/123",
        "DELETE, categories", "GET, admin/unlisted", "PATCH, admin/categories/abc",
        "DELETE, admin/medicines/123", "GET, admin/medicines/123/adjustments",
        "POST, admin/medicines/123/movements",
        "POST, categories", "PATCH, categories", "PUT, categories",
        "DELETE, medicines", "PATCH, medicines", "PUT, medicines",
        "POST, medicines/123", "DELETE, medicines/123", "PATCH, medicines/123",
        "GET, categories/", "GET, categories/123", "GET, medicines-extra",
        "GET, Medicines", "GET, medicines/123/reviews", "GET, medicines/12a",
        "POST, admin/unlisted", "PATCH, admin/unlisted", "PUT, admin/categories",
        "PATCH, admin/medicines", "GET, admin/medicines/123", "POST, admin/categories/123",
        "PATCH, admin/medicines/abc", "PATCH, admin/categories/123/extra",
        "POST, admin/medicines/abc/adjustments", "GET, admin/medicines/abc/movements",
        "POST, admin/medicines/123/adjustment", "GET, admin/medicines/123/movement",
        "POST, admin/medicines/123/adjustments/extra", "GET, admin/medicines/123/movements/extra",
        "GET, admin/medicines-extra", "POST, admin-extra/categories",
        "GET, admin/categories/", "POST, admin/medicines/", "PATCH, admin/medicines/123/",
        "POST, admin/medicines/123/adjustments/", "GET, admin/medicines/123/movements/"
    })
    void deniedByDefault(String method, String path) throws Exception {
        check(method, path, null, 401);
        check(method, path, customer, 403);
        check(method, path, admin, 403);
    }

    @ParameterizedTest
    @ValueSource(strings = {"categories", "medicines"})
    void invalidBearerRejectedEvenOnPublicReads(String path) throws Exception {
        check("GET", path, "invalid", 401);
    }

    @Test
    void invalidBearerRejectedOnMedicineDetail() throws Exception {
        check("GET", "medicines/" + activeMedicineId,
                "invalid", 401);

        check("GET", "medicines/" + inactiveMedicineId,
                "invalid", 401);

        check("GET", "medicines/" + missingMedicineId,
                "invalid", 401);
    }

    @Test
    void queryDoesNotChangeAccess() throws Exception {
        String path = "medicines/" + activeMedicineId + "?role=ADMIN";

        check("GET", path, null, 200);
        check("GET", path, customer, 200);
        check("GET", path, admin, 200);

        check("GET", "medicines/" + missingMedicineId + "?role=ADMIN",
                null, 404);

        adminOnly("GET", "admin/medicines?page=1");

        deniedByDefault("GET", "medicines/abc?id=123");

        deniedByDefault("POST",
                "admin/medicines/123/movements?_method=GET");
    }

    @ParameterizedTest
    @CsvSource({"POST, medicines", "PATCH, admin/unlisted"})
    void bodyCannotAuthorizeAnUnsupportedRoute(String method, String path) throws Exception {
        checkWithBody(method, path, 403);
    }

    private void checkWithBody(String method, String path, int adminStatus) throws Exception {
        String body = "{\"role\":\"ADMIN\"}";
        check(method, path, null, 401, body);
        check(method, path, customer, 403, body);
        check(method, path, admin, adminStatus, body);
    }

    private void check(String method, String path, String token, int expected) throws Exception {
        check(method, path, token, expected, null);
    }

    private void check(String method, String path, String token, int expected, String body) throws Exception {
        var builder = request(path).method(method, body == null
                ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        if (body != null) builder.header("Content-Type", "application/json");
        if (token != null) builder.header("Authorization", "Bearer " + token);
        var response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(expected, response.statusCode(), method + " " + path);
        var ids = response.headers().allValues("X-Request-ID");
        assertEquals(1, ids.size());
        assertEquals(4, UUID.fromString(ids.get(0)).version());
        var marker = response.headers().allValues("X-Catalog-Probe");
        if (expected == 204) {
            assertEquals(List.of("reached"), marker);
            assertTrue(response.body().isEmpty());
            return;
        }
        assertTrue(marker.isEmpty());
        assertEquals(expected == 401 ? List.of("Bearer") : List.of(),
                response.headers().allValues("WWW-Authenticate"));
        if (expected == 200) {
            var result = json.readTree(response.body());

            if (path.startsWith("medicines/")) {
                assertEquals(
                        Set.of(
                                "id", "categoryId", "sku",
                                "name", "manufacturer", "pack",
                                "description", "imageUrl", "price",
                                "inStock", "requiresPrescription"
                        ),
                        result.propertyNames()
                );

                assertEquals(activeMedicineId, result.get("id").asLong());

                assertEquals(
                        "Authorization Active Medicine",
                        result.get("name").asString()
                );

                assertEquals(
                        "Authorization test description",
                        result.get("description").asString()
                );

                assertEquals("12.30", result.get("price").asString());
                assertTrue(result.get("imageUrl").isNull());
                assertFalse(result.get("requiresPrescription").asBoolean());

            } else {
                assertEquals(
                        Set.of("items", "page", "size",
                                "totalElements", "totalPages"),
                        result.propertyNames()
                );

                assertTrue(result.get("items").isArray());
                assertEquals(0, result.get("page").asInt());
                assertEquals(20, result.get("size").asInt());
            }

            return;
        }

        var error = json.readTree(response.body());

        assertEquals(
                Set.of("code", "message", "fieldErrors", "requestId"),
                error.propertyNames()
        );

        assertEquals(ids.get(0), error.get("requestId").asString());

        assertTrue(
                error.get("fieldErrors").isObject()
                        && error.get("fieldErrors").isEmpty()
        );

        String expectedCode = switch (expected) {
            case 401 -> "UNAUTHORIZED";
            case 403 -> "FORBIDDEN";
            case 404 -> "RESOURCE_NOT_FOUND";
            default -> throw new AssertionError(
                    "Unexpected error status: " + expected
            );
        };

        String expectedMessage = switch (expected) {
            case 401 -> "Invalid credentials or expired access.";
            case 403 -> "Access denied.";
            case 404 -> "Resource not found.";
            default -> throw new AssertionError(
                    "Unexpected error status: " + expected
            );
        };

        assertEquals(expectedCode, error.get("code").asString());
        assertEquals(expectedMessage, error.get("message").asString());

    }
}
