package com.medicare.config;

import static org.junit.jupiter.api.Assertions.*;

import com.medicare.support.IsolatedMySqlInitializer;
import java.net.URI;
import java.net.http.*;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ContextConfiguration;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "server.address=127.0.0.1",
    "spring.datasource.url=${TEST_DB_URL}",
    "spring.datasource.username=${TEST_DB_USERNAME}",
    "spring.datasource.password=${TEST_DB_PASSWORD}",
    "medicare.jwt.secret=${TEST_JWT_SECRET}"
})
@ContextConfiguration(initializers = IsolatedMySqlInitializer.class)
class OpenApiIntegrationTest {
    @Value("${local.server.port}") int port;
    @Autowired ObjectMapper json;
    private final HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build();

    private String get(String path, int expected) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).GET().build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(expected, response.statusCode(), path);
        assertTrue(response.headers().firstValue("X-Request-ID").isPresent());
        return response.body();
    }

    @Test
    void uiAndConfigurationArePublic() throws Exception {
        assertTrue(get("/swagger-ui.html", 200).contains("swagger-ui-bundle.js"));
        assertTrue(get("/swagger-ui/swagger-ui-bundle.js", 200).contains("SwaggerUIBundle"));
        assertTrue(get("/swagger-ui/swagger-ui.css", 200).contains(".swagger-ui"));
        var config = json.readTree(get("/v3/api-docs/swagger-config", 200));
        assertEquals("/v3/api-docs", config.get("url").asString());
        assertFalse(config.path("persistAuthorization").asBoolean(false));
    }

    @Test
    void describesOnlyImplementedRoutesWithCorrectSecurity() throws Exception {
        var spec = json.readTree(get("/v3/api-docs", 200));
        assertTrue(spec.get("openapi").asString().startsWith("3."));
        assertEquals("MediCare API", spec.at("/info/title").asString());
        assertEquals("1.0.0", spec.at("/info/version").asString());
        assertEquals("Online Medicine Ordering Application API", spec.at("/info/description").asString());
        var scheme = spec.at("/components/securitySchemes/bearerAuth");
        assertEquals("http", scheme.get("type").asString());
        assertEquals("bearer", scheme.get("scheme").asString());
        assertEquals("JWT", scheme.get("bearerFormat").asString());
        var paths = spec.get("paths");
        assertEquals(Set.of(
                        "/api/v1/auth/register",
                        "/api/v1/auth/login",
                        "/api/v1/auth/me",
                        "/api/v1/admin/me",
                        "/api/v1/auth/logout",
                        "/api/v1/categories",
                        "/api/v1/medicines",
                        "/api/v1/medicines/{id}"),
                paths.propertyNames());
        assertTrue(spec.path("security").isEmpty());
        for (String path : paths.propertyNames()) {
            String method = path.matches(".*/(register|login|logout)") ? "post" : "get";
            var operation = paths.get(path).get(method);
            if (path.endsWith("/me") || path.endsWith("/logout")) {
                assertTrue(operation.at("/security/0/bearerAuth").isArray(), path);
                assertTrue(operation.path("parameters").isEmpty(), path);
            } else {
                assertTrue(operation.path("security").isEmpty(), path);
            }
            assertTrue(operation.at("/responses/401/headers/X-Request-ID").isObject(), path);
        }
        assertTrue(paths.get("/api/v1/admin/me").at("/get/responses/403").isObject());
        assertFalse(paths.get("/api/v1/auth/me").at("/get/responses/403").isObject());
        assertTrue(paths.get("/api/v1/auth/register").at("/post/responses/201").isObject());
        assertTrue(paths.get("/api/v1/auth/logout").at("/post/responses/204").isObject());
    }

    @Test
    void documentsDistinctCatalogPagesAndSafeAuthenticationSchemas() throws Exception {
        String body = get("/v3/api-docs", 200);
        var spec = json.readTree(body);
        var schemas = spec.at("/components/schemas");
        for (String type : Set.of("Registration", "Login")) {
            var password = schemas.get(type).at("/properties/password");
            assertTrue(password.get("writeOnly").asBoolean());
            assertEquals("password", password.get("format").asString());
            assertFalse(password.has("example"));
        }
        assertFalse(body.contains("passwordHash"));
        assertFalse(body.contains("imageKey"));
        assertFalse(schemas.has("User"));
        assertEquals(Set.of("id", "name"), schemas.get("CategorySummary").get("properties").propertyNames());
        assertEquals(Set.of("id", "categoryId", "sku", "name", "manufacturer", "pack", "imageUrl",
                "price", "inStock", "requiresPrescription"), schemas.get("MedicineSummary").get("properties").propertyNames());
        for (String route : Set.of("categories", "medicines")) {

            JsonNode operation = spec.get("paths")
                    .get("/api/v1/" + route)
                    .get("get");

            var params = operation.get("parameters");

            Set<String> expectedParams = route.equals("categories")
                    ? Set.of("page", "size")
                    : Set.of("page", "size", "q", "categoryId");

            assertEquals(expectedParams.size(), params.size());

            Set<String> actualParams = new java.util.HashSet<>();

            for (var param : params) {
                actualParams.add(param.get("name").asString());
            }

            assertEquals(expectedParams, actualParams);

            var response = operation.at("/responses/200/content");

            var page = response.iterator()
                    .next()
                    .at("/schema/$ref")
                    .asString();

            String item = route.equals("categories")
                    ? "CategorySummary"
                    : "MedicineSummary";

            assertEquals(
                    "#/components/schemas/" + item,
                    spec.at(page.substring(1))
                            .at("/properties/items/items/$ref")
                            .asString()
            );
        }
    }

    @Test
    void businessSecurityStillApplies() throws Exception {
        get("/api/v1/categories", 200);
        get("/api/v1/medicines", 200);
        get("/api/v1/auth/me", 401);
        get("/api/v1/admin/me", 401);
        get("/api/v1/unmapped", 401);
    }
}
