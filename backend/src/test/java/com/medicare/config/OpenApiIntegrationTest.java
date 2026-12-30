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
        assertEquals(Set.of("/api/v1/auth/register", "/api/v1/auth/login", "/api/v1/auth/me",
                        "/api/v1/admin/me", "/api/v1/auth/logout", "/api/v1/categories", "/api/v1/medicines",
                        "/api/v1/medicines/{id}", "/api/v1/admin/categories", "/api/v1/admin/categories/{id}",
                        "/api/v1/admin/medicines", "/api/v1/admin/medicines/{id}",
                        "/api/v1/admin/medicines/{id}/adjustments", "/api/v1/admin/medicines/{id}/movements",
                        "/api/v1/cart", "/api/v1/cart/items/{medicineId}"),
                paths.propertyNames());
        assertTrue(spec.path("security").isEmpty());
        for (String path : paths.propertyNames()) {
            if (path.startsWith("/api/v1/cart")) continue;
            String method = path.matches(".*/(register|login|logout|adjustments)") ? "post" : "get";
            if (path.startsWith("/api/v1/admin/") && path.endsWith("/{id}")) method = "patch";
            var operation = paths.get(path).get(method);
            if (path.startsWith("/api/v1/admin/categories") || path.startsWith("/api/v1/admin/medicines")) {
                assertTrue(operation.at("/security/0/bearerAuth").isArray(), path);
            } else if (path.endsWith("/me") || path.endsWith("/logout")) {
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
    void documentsCartOperations() throws Exception {
        var spec = json.readTree(get("/v3/api-docs", 200));
        var paths = spec.get("paths");

        var cart = paths.get("/api/v1/cart");
        var items = paths.get("/api/v1/cart/items/{medicineId}");

        assertNotNull(cart);
        assertNotNull(items);

        assertEquals(Set.of("get"), cart.propertyNames());
        assertEquals(Set.of("put", "delete"), items.propertyNames());

        var cartGet = cart.get("get");
        var cartPut = items.get("put");
        var cartDelete = items.get("delete");

        for (var operation : java.util.List.of(
                cartGet, cartPut, cartDelete)) {

            assertTrue(operation.at("/security/0/bearerAuth").isArray());

            assertTrue(operation.at(
                    "/responses/401/headers/X-Request-ID").isObject());
        }

        assertTrue(cartGet.path("parameters").isEmpty());

        for (String status : Set.of("200", "401", "403", "500")) {
            assertTrue(cartGet.at("/responses/" + status).isObject(),
                    "Cart GET response " + status);
        }

        for (String status : Set.of(
                "200", "400", "401", "403",
                "404", "409", "415", "500")) {
            assertTrue(cartPut.at("/responses/" + status).isObject(),
                    "Cart PUT response " + status);
        }

        assertTrue(cartPut.path("requestBody").isObject());

        for (String status : Set.of(
                "200", "400", "401", "403", "409", "500")) {
            assertTrue(cartDelete.at("/responses/" + status).isObject(),
                    "Cart DELETE response " + status);
        }

        var putParameters = new java.util.HashSet<String>();

        for (var parameter : cartPut.path("parameters")) {
            putParameters.add(parameter.get("name").asString());
        }

        assertEquals(Set.of("medicineId"), putParameters);

        var deleteParameters = new java.util.HashSet<String>();

        for (var parameter : cartDelete.path("parameters")) {
            deleteParameters.add(parameter.get("name").asString());
        }

        assertEquals(Set.of("medicineId", "cartVersion"),
                deleteParameters);
    }

    @Test
    void documentsInventoryAdjustment() throws Exception {
        var spec = json.readTree(get("/v3/api-docs", 200));
        var paths = spec.get("paths");
        var counts = new java.util.HashMap<String, Integer>();
        for (String path : paths.propertyNames()) {
            paths.get(path).propertyNames().forEach(method -> counts.merge(method, 1, Integer::sum));
        }
        assertEquals(java.util.Map.of("get", 9, "post", 6, "patch", 2, "put", 1, "delete", 1), counts);
        var post = paths.get("/api/v1/admin/medicines/{id}/adjustments").get("post");
        assertTrue(post.at("/security/0/bearerAuth").isArray());
        assertEquals("id", post.at("/parameters/0/name").asString());
        assertEquals("int64", post.at("/parameters/0/schema/format").asString());
        assertEquals(1, post.at("/parameters/0/schema/minimum").asInt());
        assertTrue(post.at("/requestBody/required").asBoolean());
        assertEquals("#/components/schemas/AdminInventoryAdjustment",
                post.at("/requestBody/content/application~1json/schema/$ref").asString());
        var schema = spec.at("/components/schemas/AdminInventoryAdjustment");
        var fields = Set.of("version", "delta", "reason");
        assertEquals(fields, schema.get("properties").propertyNames());
        var required = new java.util.HashSet<String>();
        schema.get("required").forEach(node -> required.add(node.asString()));
        assertEquals(fields, required);
        assertFalse(schema.get("additionalProperties").asBoolean());
        assertEquals("int64", schema.at("/properties/version/format").asString());
        assertEquals(0, schema.at("/properties/version/minimum").asLong());
        var delta = schema.at("/properties/delta");
        assertEquals("int32", delta.get("format").asString());
        assertEquals(Integer.MIN_VALUE, delta.get("minimum").asInt());
        assertEquals(Integer.MAX_VALUE, delta.get("maximum").asInt());
        var zero = delta.get("not");
        if (zero.has("$ref")) zero = spec.at(zero.get("$ref").asString().substring(1));
        assertEquals(0, zero.get("minimum").asInt());
        assertEquals(0, zero.get("maximum").asInt());
        assertEquals(1, schema.at("/properties/reason/minLength").asInt());
        assertEquals(300, schema.at("/properties/reason/maxLength").asInt());
        assertEquals("#/components/schemas/AdminInventoryAdjustmentResponse",
                post.at("/responses/201/content/application~1json/schema/$ref").asString());
        var response = spec.at("/components/schemas/AdminInventoryAdjustmentResponse/properties");
        assertEquals(Set.of("movement", "stock", "version"), response.propertyNames());
        assertEquals("#/components/schemas/AdminInventoryMovement", response.at("/movement/$ref").asString());
        assertEquals(Set.of("id","medicineId","kind","delta","balance","reason","actorId","createdAt"),
                spec.at("/components/schemas/AdminInventoryMovement/properties").propertyNames());
        for (String code : Set.of("201","400","401","403","404","409","415","500")) {
            var status = post.get("responses").get(code);
            assertTrue(status.at("/headers/X-Request-ID").isObject());
            if (!code.equals("201")) assertEquals("#/components/schemas/Problem",
                    status.at("/content/application~1json/schema/$ref").asString());
        }
        assertTrue(post.at("/responses/401/headers/WWW-Authenticate").isObject());
    }

    @Test
    void documentsStrictMedicineUpdate() throws Exception {
        var spec = json.readTree(get("/v3/api-docs", 200));
        var patch = spec.path("paths").path("/api/v1/admin/medicines/{id}").path("patch");
        assertTrue(patch.at("/requestBody/required").asBoolean());
        assertEquals("id", patch.at("/parameters/0/name").asString());
        assertEquals("int64", patch.at("/parameters/0/schema/format").asString());
        assertEquals("#/components/schemas/AdminMedicineUpdate",
                patch.at("/requestBody/content/application~1json/schema/$ref").asString());
        var schema = spec.at("/components/schemas/AdminMedicineUpdate");
        assertEquals(2, schema.get("minProperties").asInt());
        assertFalse(schema.get("additionalProperties").asBoolean());
        assertEquals(1, schema.get("required").size());
        assertEquals("version", schema.at("/required/0").asString());
        assertEquals(Set.of("version","categoryId","name","manufacturer","pack","description","price",
                "requiresPrescription","active"), schema.get("properties").propertyNames());
        assertEquals("^(0|[1-9][0-9]{0,9})(\\.[0-9]{1,2})?$", schema.at("/properties/price/pattern").asString());
        assertEquals("#/components/schemas/AdminMedicine",
                patch.at("/responses/200/content/application~1json/schema/$ref").asString());
        for (String code : Set.of("200","400","401","403","404","409","415","500")) {
            assertTrue(patch.at("/responses/" + code + "/headers/X-Request-ID").isObject(), code);
        }
    }

    @Test
    void documentsStrictMedicineCreation() throws Exception {
        var spec = json.readTree(get("/v3/api-docs", 200));
        var post = spec.path("paths").path("/api/v1/admin/medicines").path("post");
        assertTrue(post.at("/security/0/bearerAuth").isArray());
        assertTrue(post.at("/requestBody/required").asBoolean());
        assertEquals("#/components/schemas/AdminMedicineCreate",
                post.at("/requestBody/content/application~1json/schema/$ref").asString());
        var schema = spec.at("/components/schemas/AdminMedicineCreate");
        var fields = schema.get("properties");
        var names = Set.of("categoryId", "sku", "name", "manufacturer", "pack", "description", "price", "requiresPrescription");
        assertEquals(names, fields.propertyNames());
        var required = new java.util.HashSet<String>();
        schema.get("required").forEach(field -> required.add(field.asString()));
        assertEquals(names, required);
        assertFalse(schema.get("additionalProperties").asBoolean());
        assertEquals("int64", fields.at("/categoryId/format").asString());
        assertEquals(1, fields.at("/categoryId/minimum").asInt());
        java.util.Map.of("sku", 64, "name", 160, "manufacturer", 160, "pack", 100).forEach((key, max) -> {
            assertEquals(1, fields.get(key).get("minLength").asInt());
            assertEquals(max.intValue(), fields.get(key).get("maxLength").asInt());
        });
        assertTrue(fields.at("/description/description").asString().contains("65535 UTF-8 bytes"));
        assertFalse(fields.get("description").has("maxLength"));
        assertEquals("string", fields.at("/price/type").asString());
        assertTrue(fields.at("/price/pattern").asString().contains("[0-9]"));
        assertEquals("boolean", fields.at("/requiresPrescription/type").asString());
        var responses = post.get("responses");
        assertEquals(Set.of("201","400","401","403","404","409","415","500"), responses.propertyNames());
        assertEquals("#/components/schemas/AdminMedicine",
                responses.at("/201/content/application~1json/schema/$ref").asString());
        assertTrue(responses.at("/201/headers/Location").isObject());
        for (var response : responses) assertTrue(response.at("/headers/X-Request-ID").isObject());
    }

    @Test
    void adminMedicineListingHasDedicatedPageAndSixFilters() throws Exception {
        var spec = json.readTree(get("/v3/api-docs", 200));
        var route = spec.get("paths").get("/api/v1/admin/medicines");
        assertEquals(Set.of("get", "post"), route.propertyNames());
        var get = route.get("get");
        assertEquals(Set.of("200", "400", "401", "403", "500"), get.get("responses").propertyNames());
        var names = new java.util.HashSet<String>();
        for (var param : get.get("parameters")) {
            assertEquals("query", param.get("in").asString());
            assertTrue(names.add(param.get("name").asString()));
            assertFalse(param.get("description").asString().isBlank());
        }
        assertEquals(Set.of("q", "categoryId", "active", "lowStock", "page", "size"), names);
        var page = get.at("/responses/200/content").iterator().next().at("/schema/$ref").asString();
        assertEquals("#/components/schemas/AdminMedicine",
                spec.at(page.substring(1)).at("/properties/items/items/$ref").asString());
        assertEquals(Set.of("id", "categoryId", "categoryName", "sku", "name", "manufacturer", "pack",
                        "description", "imageUrl", "price", "stock", "requiresPrescription", "active", "version"),
                spec.at("/components/schemas/AdminMedicine/properties").propertyNames());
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
            JsonNode operation = spec.get("paths").get("/api/v1/" + route).get("get");
            var params = operation.get("parameters");
            var expected = route.equals("categories") ? Set.of("page", "size")
                    : Set.of("page", "size", "q", "categoryId");
            assertEquals(expected.size(), params.size());
            var names = new java.util.HashSet<String>();
            for (var param : params) {
                String name = param.get("name").asString();
                names.add(name);
                assertFalse(param.get("description").asString().isBlank());
                if (name.equals("categoryId")) assertEquals(1, param.at("/schema/minimum").asInt());
                if (name.equals("q")) assertEquals(1, param.at("/schema/minLength").asInt());
            }
            assertEquals(expected, names);
            var response = operation.at("/responses/200/content");
            var page = response.iterator().next().at("/schema/$ref").asString();
            String item = route.equals("categories") ? "CategorySummary" : "MedicineSummary";
            assertEquals("#/components/schemas/" + item,
                    spec.at(page.substring(1)).at("/properties/items/items/$ref").asString());
        }
    }

    @Test
    void medicineDetailDocumentsRequiredIdAndSeparatePublicSchema() throws Exception {
        var spec = json.readTree(get("/v3/api-docs", 200));
        var operation = spec.get("paths").get("/api/v1/medicines/{id}").get("get");
        assertTrue(operation.path("security").isEmpty());
        assertEquals(1, operation.get("parameters").size());
        var id = operation.at("/parameters/0");
        assertEquals("id", id.get("name").asString());
        assertEquals("path", id.get("in").asString());
        assertTrue(id.get("required").asBoolean());
        assertEquals("int64", id.at("/schema/format").asString());
        assertEquals(1, id.at("/schema/minimum").asInt());
        assertEquals("#/components/schemas/MedicineDetail",
                operation.at("/responses/200/content").iterator().next().at("/schema/$ref").asString());
        assertEquals("#/components/schemas/Problem",
                operation.at("/responses/404/content/application~1json/schema/$ref").asString());
        assertEquals(Set.of("id", "categoryId", "sku", "name", "manufacturer", "pack", "description",
                        "imageUrl", "price", "inStock", "requiresPrescription"),
                spec.at("/components/schemas/MedicineDetail/properties").propertyNames());
    }

    @Test
    void documentsAdminCategoryListing() throws Exception {
        var spec = json.readTree(get("/v3/api-docs", 200));
        var route = spec.get("paths").get("/api/v1/admin/categories");
        assertEquals(Set.of("get", "post"), route.propertyNames());
        var operation = route.get("get");
        assertFalse(operation.get("summary").asString().isBlank());
        assertFalse(operation.get("description").asString().isBlank());
        var names = new java.util.HashSet<String>();
        for (var parameter : operation.get("parameters")) {
            assertEquals("query", parameter.get("in").asString());
            assertFalse(parameter.path("required").asBoolean(false));
            String name = parameter.get("name").asString();
            assertTrue(names.add(name));
            assertEquals(name.equals("active") ? "boolean" : "integer", parameter.at("/schema/type").asString());
        }
        assertEquals(Set.of("page", "size", "active"), names);
        for (String status : Set.of("400", "401", "403")) {
            assertEquals("#/components/schemas/Problem",
                    operation.at("/responses/" + status + "/content/application~1json/schema/$ref").asString());
        }
        var page = operation.at("/responses/200/content").iterator().next().at("/schema/$ref").asString();
        assertEquals("#/components/schemas/AdminCategory",
                spec.at(page.substring(1)).at("/properties/items/items/$ref").asString());
        assertEquals(Set.of("id", "name", "active", "version"),
                spec.at("/components/schemas/AdminCategory/properties").propertyNames());
    }

    @Test
    void documentsCategoryCreationWithBearerAndNameOnly() throws Exception {
        var spec = json.readTree(get("/v3/api-docs", 200));
        var post = spec.get("paths").get("/api/v1/admin/categories").get("post");
        assertTrue(post.at("/security/0/bearerAuth").isArray());
        assertTrue(post.at("/requestBody/required").asBoolean());
        String ref = post.at("/requestBody/content/application~1json/schema/$ref").asString();
        var request = spec.at(ref.substring(1));
        assertEquals(Set.of("name"), request.get("properties").propertyNames());
        assertEquals("string", request.at("/properties/name/type").asString());
        assertEquals("name", request.at("/required/0").asString());
        assertEquals("#/components/schemas/AdminCategory",
                post.at("/responses/201/content").iterator().next().at("/schema/$ref").asString());
        assertTrue(post.at("/responses/201/headers/X-Request-ID").isObject());
        for (String status : Set.of("400", "401", "403", "409", "415", "500")) {
            assertEquals("#/components/schemas/Problem",
                    post.at("/responses/" + status + "/content/application~1json/schema/$ref").asString());
        }
    }

    @Test
    void documentsStrictCategoryPatch() throws Exception {
        var spec = json.readTree(get("/v3/api-docs", 200));
        var route = spec.get("paths").get("/api/v1/admin/categories/{id}");
        assertEquals(Set.of("patch"), route.propertyNames());
        var patch = route.get("patch");
        assertTrue(patch.at("/security/0/bearerAuth").isArray());
        var id = patch.at("/parameters/0");
        assertEquals("id", id.get("name").asString());
        assertTrue(id.get("required").asBoolean());
        assertEquals("int64", id.at("/schema/format").asString());
        assertEquals(1, id.at("/schema/minimum").asInt());
        assertTrue(patch.at("/requestBody/required").asBoolean());
        var schema = spec.at(patch.at("/requestBody/content/application~1json/schema/$ref").asString().substring(1));
        assertEquals(Set.of("name", "active", "version"), schema.get("properties").propertyNames());
        assertEquals(1, schema.get("required").size());
        assertEquals("version", schema.at("/required/0").asString());
        assertEquals("int64", schema.at("/properties/version/format").asString());
        assertEquals(0, schema.at("/properties/version/minimum").asInt());
        assertEquals("boolean", schema.at("/properties/active/type").asString());
        assertEquals("string", schema.at("/properties/name/type").asString());
        assertFalse(schema.get("additionalProperties").asBoolean());
        assertTrue(patch.get("description").asString().contains("at least one"));
        assertEquals("#/components/schemas/AdminCategory",
                patch.at("/responses/200/content").iterator().next().at("/schema/$ref").asString());
        for (String status : Set.of("400", "401", "403", "404", "409", "415", "500")) {
            assertEquals("#/components/schemas/Problem",
                    patch.at("/responses/" + status + "/content/application~1json/schema/$ref").asString());
        }
    }

    @Test
    void businessSecurityStillApplies() throws Exception {
        get("/api/v1/categories", 200);
        get("/api/v1/medicines", 200);
        get("/api/v1/auth/me", 401);
        get("/api/v1/admin/me", 401);
        get("/api/v1/unmapped", 401);
        get("/api/v1/cart", 401);
    }

    @Test
    void documentsAdminMovementHistory() throws Exception {
        var spec = json.readTree(get("/v3/api-docs", 200));
        var path = spec.get("paths").get("/api/v1/admin/medicines/{id}/movements");
        assertEquals(Set.of("get"), path.propertyNames());
        var op = path.get("get");
        assertTrue(op.at("/security/0/bearerAuth").isArray());
        assertFalse(op.has("requestBody"));
        var params = new java.util.HashMap<String, JsonNode>();
        assertEquals(3, op.get("parameters").size());
        for (var param : op.get("parameters")) params.put(param.get("name").asString(), param);
        assertEquals(Set.of("id", "page", "size"), params.keySet());
        var id = params.get("id");
        assertTrue(id.get("required").asBoolean());
        assertEquals("path", id.get("in").asString());
        assertEquals("int64", id.at("/schema/format").asString());
        assertEquals(1, id.at("/schema/minimum").asInt());
        for (String name : Set.of("page", "size")) {
            var p = params.get(name);
            assertEquals("query", p.get("in").asString());
            assertEquals(name.equals("page") ? 0 : 20, p.get("schema").get("default").asInt());
            assertEquals(name.equals("page") ? 0 : 1, p.get("schema").get("minimum").asInt());
        }
        assertEquals(100, params.get("size").at("/schema/maximum").asInt());
        assertEquals(Set.of("200","400","401","403","404","500"), op.get("responses").propertyNames());
        var ref = op.at("/responses/200/content").iterator().next().at("/schema/$ref").asString();
        var page = spec.at(ref.substring(1)).get("properties");
        assertEquals(Set.of("items", "page", "size", "totalElements", "totalPages"), page.propertyNames());
        assertEquals("#/components/schemas/AdminInventoryMovement", page.at("/items/items/$ref").asString());
        var fields = spec.at("/components/schemas/AdminInventoryMovement/properties");
        assertEquals(Set.of("id","medicineId","kind","delta","balance","reason","actorId","createdAt"), fields.propertyNames());
        assertEquals("date-time", fields.at("/createdAt/format").asString());
    }
}
