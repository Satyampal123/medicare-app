package com.medicare;

import com.medicare.support.IsolatedMySqlInitializer;
import org.springframework.test.context.ContextConfiguration;
import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.*;
import java.net.URI;
import java.net.http.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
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
class AuthenticationTest {
    @Value("${local.server.port}") int port;
    @Value("${medicare.jwt.secret}") String secret;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    final HttpClient http = HttpClient.newHttpClient();
    final String email = UUID.randomUUID() + "@example.test";
    final String password = UUID.randomUUID().toString();

    String request(String path, String token, Map<String,String> data, int expected) throws Exception {
        String body = send(path, token, data == null ? null : json.writeValueAsString(data), expected);
        if (data != null && data.containsKey("password") && !data.get("password").isBlank()) {
            assertFalse(body.contains(data.get("password")));
        }
        return body;
    }

    private String send(String path, String token, String payload, int expected) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/" + path));
        String clientId = UUID.randomUUID().toString();
        builder.header("X-Request-ID", clientId);
        if (token != null) builder.header("Authorization", "Bearer " + token);
        if (payload != null) builder.header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(payload));
        var response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(expected, response.statusCode(), path);
        var requestIds = response.headers().allValues("X-Request-ID");
        assertEquals(1, requestIds.size(), path);
        assertEquals(4, UUID.fromString(requestIds.get(0)).version(), path);
        assertNotEquals(clientId, requestIds.get(0));
        assertFalse(response.body().contains(password));
        assertFalse(response.body().contains("passwordHash"));
        assertFalse(response.body().contains("$2"));
        assertFalse(response.body().contains(secret));
        if (token != null) assertFalse(response.body().contains(token));
        if (expected >= 400) {
            assertError(response, requestIds.get(0));
            boolean challenge = expected == 401 && !path.equals("auth/login");
            assertEquals(challenge ? List.of("Bearer") : List.of(),
                    response.headers().allValues("WWW-Authenticate"));
        } else if (expected == 204) {
            assertTrue(response.body().isEmpty());
        } else {
            var result = json.readTree(response.body());
            assertEquals(path.equals("auth/login"), result.has("accessToken"));
            var profile = path.equals("auth/login") ? result.get("user") : result;
            assertEquals(Set.of("id", "name", "email", "role"), profile.propertyNames());
            assertEquals(email, profile.get("email").asString());
        }
        return response.body();
    }

    private void assertError(HttpResponse<String> response, String id) {
        var error = json.readTree(response.body());
        assertEquals(Set.of("code", "message", "fieldErrors", "requestId"), error.propertyNames());
        assertEquals(id, error.get("requestId").asString());
        var fields = error.get("fieldErrors");
        assertTrue(fields.isObject());
        if (response.statusCode() != 400) assertTrue(fields.isEmpty());
        for (String field : fields.propertyNames()) {
            assertTrue(Set.of("name", "email", "password").contains(field));
            assertTrue("Invalid value".equals(fields.get(field).asString()));
        }
        String code = switch (response.statusCode()) {
            case 400 -> "INVALID_INPUT";
            case 401 -> "UNAUTHORIZED";
            case 403 -> "FORBIDDEN";
            case 409 -> "EMAIL_EXISTS";
            default -> throw new AssertionError("Unexpected error status");
        };
        String message = switch (response.statusCode()) {
            case 400 -> "Check your input and try again.";
            case 401 -> "Invalid credentials or expired access.";
            case 403 -> "Access denied.";
            case 409 -> "Email already registered.";
            default -> throw new AssertionError("Unexpected error status");
        };
        assertTrue(code.equals(error.get("code").asString()), "Unexpected error code");
        assertTrue(message.equals(error.get("message").asString()), "Unexpected error message");
    }

    Map<String,String> registration() {
        return new HashMap<>(Map.of("name","Test", "email",email, "password",password));
    }

    long register() throws Exception {
        var profile = json.readTree(request("auth/register", null, registration(), 201));
        assertEquals("CUSTOMER", profile.get("role").asString());
        return profile.get("id").asLong();
    }

    String login() throws Exception {
        return login("CUSTOMER");
    }

    String login(String role) throws Exception {
        var body = request("auth/login", null, Map.of("email",email,"password",password), 200);
        var access = json.readTree(body);
        assertEquals(role, access.get("user").get("role").asString());
        String token = access.get("accessToken").asString();
        var claims = SignedJWT.parse(token).getJWTClaimsSet();
        assertEquals(900, claims.getExpirationTime().toInstant().getEpochSecond()
                - claims.getIssueTime().toInstant().getEpochSecond());
        assertEquals(claims.getExpirationTime().toInstant(), Instant.parse(access.get("expiresAt").asString()));
        return token;
    }

    @Test void registrationAndDuplicate() throws Exception {
        register();
        assertTrue(db.queryForObject("select password_hash from users where email=?", String.class, email)
            .startsWith("$2"));
        var duplicate = registration();
        duplicate.put("email", " " + email.toUpperCase(Locale.ROOT) + " ");
        request("auth/register", null, duplicate, 409);
    }

    @Test void validationAndRoleInjection() throws Exception {
        for (var invalid : List.of(Map.of("role","ADMIN"), Map.of("password","short"),
                Map.of("password","é".repeat(37)), Map.of("email","invalid"))) {
            var input = registration();
            input.putAll(invalid);
            request("auth/register", null, input, 400);
        }
    }

    @Test void wrongPassword() throws Exception {
        register();
        request("auth/login", null, Map.of("email",email,"password","incorrect"), 401);
    }

    @Test void customerLoginAndLogout() throws Exception {
        register();
        var token = login();
        assertEquals("CUSTOMER", json.readTree(request("auth/me", token, null, 200)).get("role").asString());
        request("admin/me", token, null, 403);
        request("auth/logout", token, Map.of(), 204);
        request("auth/me", token, null, 401);
        request("auth/logout", token, Map.of(), 401);
    }

    @Test void adminAndDeactivation() throws Exception {
        long id = register();
        db.update("update users set role='ADMIN', version=version+1 where id=?", id);
        request("auth/login", null, Map.of("email", email, "password", "incorrect"), 401);
        var token = login("ADMIN");
        assertEquals("ADMIN", json.readTree(request("admin/me", token, null, 200)).get("role").asString());
        assertEquals("ADMIN", json.readTree(request("auth/me", token, null, 200)).get("role").asString());
        db.update("update users set active=false where id=?", id);
        request("admin/me", token, null, 401);
        request("auth/login", null, Map.of("email", email, "password", password), 401);
    }

    @Test void normalizedRegistrationAndLogin() throws Exception {
        var input = registration();
        input.put("email", " " + email.toUpperCase(Locale.ROOT) + " ");
        request("auth/register", null, input, 201);
        input.remove("name");
        request("auth/login", null, input, 200);
    }

    @Test void blankFieldsAndPasswordBoundaries() throws Exception {
        for (String field : List.of("name", "email", "password")) {
            var input = registration();
            input.put(field, "  ");
            request("auth/register", null, input, 400);
        }
        var input = registration();
        for (String invalid : List.of(password.substring(0, 14), password.repeat(2) + "x",
                "\u00e9".repeat(36) + "x")) {
            input.put("password", invalid);
            request("auth/register", null, input, 400);
        }
        input.put("password", password.substring(0, 15));
        request("auth/register", null, input, 201);
    }

    @Test void acceptsExactly72Utf8BytesAndRejectsOverflowAtLogin() throws Exception {
        var input = registration();
        input.put("password", "\u00e9".repeat(36));
        request("auth/register", null, input, 201);
        input.remove("name");
        request("auth/login", null, input, 200);
        input.put("password", "\u00e9".repeat(36) + "x");
        request("auth/login", null, input, 400);
    }

    @Test void unknownEmailAndMalformedLogin() throws Exception {
        request("auth/login", null, Map.of("email", email, "password", password), 401);
        request("auth/login", null, Map.of("email", email), 400);
        request("auth/login", null, Map.of("password", password), 400);
        send("auth/login", null, "{", 400);
    }

    @Test void protectedRoutesAndDefaultDeny() throws Exception {
        for (String bearer : new String[]{null, "invalid"}) {
            request("auth/logout", bearer, Map.of(), 401);
            request("admin/me", bearer, null, 401);
        }
        request("unmapped", null, null, 401);
        register();
        request("unmapped", login(), null, 403);
    }

    @Test void invalidTokens() throws Exception {
        request("auth/me", null, null, 401);
        request("auth/me", "invalid", null, 401);
        register();
        String token = login();
        String[] parts = token.split("\\.");
        request("auth/me", parts[0]+"."+parts[1]+"."+(parts[2].startsWith("A")?"B":"A")+parts[2].substring(1), null, 401);
    }

    @Test void expiredSignedToken() throws Exception {
        long id = register();
        var now = Instant.now();
        var claims = new JWTClaimsSet.Builder().subject(Long.toString(id)).claim("ver", 0)
            .issuer("medicare").audience("medicare-api").issueTime(Date.from(now.minusSeconds(901)))
            .expirationTime(Date.from(now.minusSeconds(1))).build();
        var jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        jwt.sign(new MACSigner(Base64.getDecoder().decode(secret)));
        request("auth/me", jwt.serialize(), null, 401);
    }
}
