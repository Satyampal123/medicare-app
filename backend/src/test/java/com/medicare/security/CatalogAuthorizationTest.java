package com.medicare.security;

import com.medicare.catalog.domain.Category;
import com.medicare.catalog.domain.Medicine;
import com.medicare.catalog.persistence.CategoryRepository;
import com.medicare.catalog.persistence.MedicineRepository;
import com.medicare.support.IsolatedMySqlInitializer;
import java.math.BigDecimal;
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
    @Autowired CategoryRepository categories;
    @Autowired MedicineRepository medicines;
    private long medicineId;
    private long inactiveId;
    @Autowired ObjectMapper json;
    private final HttpClient http = HttpClient.newHttpClient();
    private String customer;
    private String admin;

    // Deliberately accept even the forbidden methods and paths to expose a missed security rule.
    @TestComponent
    @RestController
    @RequestMapping("/api/v1")
    static class Probe {
        @RequestMapping({"/categories", "/medicines", "/medicines/", "/medicines/{id}",
            "/medicines/{id}/", "/medicines/{id}/{extra}", "/admin/categories",
            "/admin/categories/{id}",
            "/admin/unlisted",
            "/categories/", "/categories/{id}", "/medicines-extra", "/Medicines",
            "/admin/categories/", "/admin/medicines/", "/admin/medicines/{id}/",
            "/admin/medicines/{id}/adjustments/", "/admin/medicines/{id}/movements/",
            "/admin/medicines/{id}/adjustments/{extra}", "/admin/medicines/{id}/movements/{extra}",
            "/admin/medicines/{id}/adjustment", "/admin/medicines/{id}/movement",
            "/admin/categories/{id}/extra", "/admin/medicines-extra", "/admin-extra/categories"})
        ResponseEntity<Void> reached() {
            return ResponseEntity.noContent().header("X-Catalog-Probe", "reached").build();
        }

        @RequestMapping(value = "/admin/medicines", method = RequestMethod.PATCH)
        ResponseEntity<Void> medicineWrites() {
            return reached();
        }
    }

    @BeforeAll
    void identities() throws Exception {
        customer = login("CUSTOMER");
        admin = login("ADMIN");
        var category = categories.saveAndFlush(new Category("Authorization " + UUID.randomUUID()));
        medicineId = medicines.saveAndFlush(sample(category)).id();
        var inactive = sample(category);
        inactive.deactivate();
        inactiveId = medicines.saveAndFlush(inactive).id();
    }

    private Medicine sample(Category category) {
        return new Medicine(category, UUID.randomUUID().toString(), "Sample", "Maker", "Pack",
                "Authorization fixture", null, BigDecimal.ONE, false);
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
    void publicDetail() throws Exception {
        publicRead("medicines/" + medicineId);
        check("GET", "medicines/" + medicineId, "invalid", 401);
        for (String token : new String[]{null, customer, admin}) {
            check("GET", "medicines/" + inactiveId, token, 404);
            check("GET", "medicines/" + Long.MAX_VALUE, token, 404);
        }
    }

    @Test
    void adminListingRequiresAdministrator() throws Exception {
        adminOnly("admin/medicines");
    }

    @Test
    void realHistoryRequiresAdministratorBeforeValidation() throws Exception {
        var category = categories.saveAndFlush(new Category("History " + UUID.randomUUID()));
        var medicine = medicines.saveAndFlush(sample(category));
        String route = "admin/medicines/" + medicine.id() + "/movements";
        adminOnly(route);
        check("GET", route + "?size=101", null, 401);
        check("GET", route + "?size=101", customer, 403);
        for (String method : List.of("PUT", "PATCH", "DELETE", "OPTIONS")) {
            deniedByDefault(method, route);
        }
        for (String invalid : List.of("-1", "1.5")) {
            deniedByDefault("GET", "admin/medicines/" + invalid + "/movements");
        }
        deniedByDefault("GET", "medicines/" + medicine.id() + "/movements");
        var head = http.send(request(route).header("Authorization", "Bearer " + admin)
                .method("HEAD", HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.discarding());
        assertEquals(403, head.statusCode());
    }

    private void adminOnly(String path) throws Exception {
        check("GET", path, null, 401);
        check("GET", path, "invalid", 401);
        check("GET", path, customer, 403);
        check("GET", path, admin, 200);
    }

    @Test
    void adjustmentRequiresAdministratorBeforeParsing() throws Exception {
        var category = categories.saveAndFlush(new Category("Inventory " + UUID.randomUUID()));
        var medicine = medicines.saveAndFlush(sample(category));
        String path = "admin/medicines/" + medicine.id() + "/adjustments";
        String body = json.writeValueAsString(Map.of("version", 0, "delta", 8, "reason", "Count"));
        for (String input : List.of(body, "{", "{\"role\":\"ADMIN\"}")) {
            check("POST", path, null, 401, input);
            check("POST", path, "invalid", 401, input);
            check("POST", path, customer, 403, input);
        }
        assertEquals(0, medicines.findById(medicine.id()).orElseThrow().stock());
        var response = http.send(request(path).header("Authorization", "Bearer " + admin)
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(201, response.statusCode());
        assertTrue(response.headers().allValues("X-Catalog-Probe").isEmpty());
        assertEquals(8, medicines.findById(medicine.id()).orElseThrow().stock());
        assertEquals(medicine.id().longValue(), json.readTree(response.body()).at("/movement/medicineId").asLong());
    }

    @Test
    void adminMedicineCreationRequiresRealAdministrator() throws Exception {
        var category = categories.saveAndFlush(new Category("Create " + UUID.randomUUID()));
        String sku = UUID.randomUUID().toString();
        String path = "admin/medicines";
        String body = json.writeValueAsString(Map.of("categoryId", category.id(), "sku", sku, "name", "Test",
                "manufacturer", "Sample", "description", "Synthetic", "pack", "Box",
                "price", "12", "requiresPrescription", false));
        for (String input : List.of(body, "{", "{\"role\":\"ADMIN\"}")) {
            check("POST", path, null, 401, input);
            check("POST", path, "invalid", 401, input);
            check("POST", path, customer, 403, input);
        }
        assertFalse(medicines.existsBySku(sku));
        check("POST", path, admin, 201, body);
        assertTrue(medicines.existsBySku(sku));
    }

    @Test
    void medicinePatchRequiresRealAdministrator() throws Exception {
        var category = categories.saveAndFlush(new Category("Patch " + UUID.randomUUID()));
        long editedId = medicines.saveAndFlush(sample(category)).id();
        String path = "admin/medicines/" + editedId;
        String body = json.writeValueAsString(Map.of("version", 0, "active", false));
        for (String input : List.of(body, "{", "{\"role\":\"ADMIN\"}")) {
            check("PATCH", path, null, 401, input);
            check("PATCH", path, "invalid", 401, input);
            check("PATCH", path, customer, 403, input);
        }
        assertTrue(medicines.findById(editedId).orElseThrow().active());
        check("PATCH", path, admin, 200, body);
        assertFalse(medicines.findById(editedId).orElseThrow().active());
    }

    @Test
    void adminPatchRequiresCurrentAdminAndUsesPersistedVersion() throws Exception {
        var category = categories.saveAndFlush(new Category("Before " + UUID.randomUUID()));
        String path = "admin/categories/" + category.id();
        String name = "After " + UUID.randomUUID();
        String body = json.writeValueAsString(Map.of("name", name, "version", category.version()));
        check("PATCH", path, null, 401, body);
        check("PATCH", path, "invalid", 401, body);
        check("PATCH", path, customer, 403, body);
        check("PATCH", path, customer, 403, "{\"role\":\"ADMIN\"}");
        var response = http.send(request(path).header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + admin).method("PATCH", HttpRequest.BodyPublishers.ofString(body))
                .build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode());
        assertTrue(response.headers().allValues("X-Catalog-Probe").isEmpty());
        var updated = json.readTree(response.body());
        assertEquals(name, updated.get("name").asString());
        assertEquals(category.version() + 1, updated.get("version").asLong());
    }

    @Test
    void adminCategoryCreationRequiresAdminAndUsesProductionController() throws Exception {
        String path = "admin/categories";
        String name = "Authorization create " + UUID.randomUUID();
        String body = json.writeValueAsString(Map.of("name", name));
        long before = db.queryForObject("select count(*) from audit_events", Long.class);
        check("POST", path, null, 401, body);
        check("POST", path, "invalid", 401, body);
        check("POST", path, customer, 403, body);
        check("POST", path, customer, 403, "{\"role\":\"ADMIN\"}");
        assertFalse(categories.existsByNameIgnoreCase(name));
        assertEquals(before, db.queryForObject("select count(*) from audit_events", Long.class));
        var response = http.send(request(path).header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + admin).POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(201, response.statusCode());
        assertTrue(response.headers().allValues("X-Catalog-Probe").isEmpty());
        assertEquals(4, UUID.fromString(response.headers().firstValue("X-Request-ID").orElseThrow()).version());
        assertEquals(name, json.readTree(response.body()).get("name").asString());
    }

    @Test
    void adminCategoryListingUsesProductionController() throws Exception {
        String path = "admin/categories";
        check("GET", path, null, 401);
        check("GET", path, "invalid", 401);
        check("GET", path, customer, 403);
        check("GET", path, admin, 200);
        check("GET", path + "?active=false", customer, 403);
    }

    @ParameterizedTest
    @CsvSource({
        "GET, medicines/abc", "GET, medicines/-1", "GET, medicines/1.5",
        "DELETE, admin/categories",
        "DELETE, admin/categories/123", "PATCH, admin/categories/123/status",
        "PATCH, admin/categories/-1", "PATCH, admin/categories/1.5",
        "GET, medicines/123/extra", "GET, medicines/123/anything",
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
        "PATCH, admin/medicines/abc", "PATCH, admin/medicines/-1", "PATCH, admin/medicines/1.5", "PATCH, admin/categories/123/extra",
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
    @ValueSource(strings = {"categories", "medicines", "medicines/123"})
    void invalidBearerRejectedEvenOnPublicReads(String path) throws Exception {
        check("GET", path, "invalid", 401);
    }

    @Test
    void queryDoesNotChangeAccess() throws Exception {
        String filtered = "medicines?q=tablet&categoryId=1";
        check("GET", filtered, null, 200);
        check("GET", filtered, customer, 200);
        check("GET", filtered, admin, 200);
        check("GET", filtered, "invalid", 401);
        publicRead("medicines/" + medicineId + "?role=ADMIN");
        adminOnly("admin/medicines?page=1");
        deniedByDefault("GET", "medicines/abc?id=123");
        deniedByDefault("POST", "admin/medicines/123/movements?_method=GET");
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
        if (expected == 201) {
            assertTrue(json.readTree(response.body()).get("id").asLong() > 0);
            return;
        }
        if (expected == 200) {
            var page = json.readTree(response.body());
            if (method.equals("PATCH")) {
                assertEquals("admin/medicines/" + page.get("id").asLong(), path);
                assertEquals(1, page.get("version").asLong());
                assertFalse(page.get("active").asBoolean());
                return;
            }
            if (path.startsWith("medicines/")) {
                assertEquals(medicineId, page.get("id").asLong());
                assertEquals("Authorization fixture", page.get("description").asString());
                return;
            }
            assertEquals(Set.of("items", "page", "size", "totalElements", "totalPages"), page.propertyNames());
            assertTrue(page.get("items").isArray());
            assertEquals(path.equals("admin/medicines?page=1") ? 1 : 0, page.get("page").asInt());
            assertEquals(20, page.get("size").asInt());
            return;
        }
        var error = json.readTree(response.body());
        assertEquals(Set.of("code", "message", "fieldErrors", "requestId"), error.propertyNames());
        assertEquals(ids.get(0), error.get("requestId").asString());
        assertTrue(error.get("fieldErrors").isObject() && error.get("fieldErrors").isEmpty());
        if (expected == 404) {
            assertEquals("RESOURCE_NOT_FOUND", error.get("code").asString());
            assertEquals("Resource not found.", error.get("message").asString());
            return;
        }
        assertEquals(expected == 401 ? "UNAUTHORIZED" : "FORBIDDEN", error.get("code").asString());
        assertEquals(expected == 401 ? "Invalid credentials or expired access." : "Access denied.",
                error.get("message").asString());
    }
}
