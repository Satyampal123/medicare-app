package com.medicare;

import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import static org.junit.jupiter.api.Assertions.*;

class ConfigurationTest {
    private final MockEnvironment env = new MockEnvironment()
        .withProperty("spring.datasource.url", "${DB_URL:jdbc:mysql://localhost:3306/medicare}")
        .withProperty("spring.datasource.username", "${DB_USERNAME}")
        .withProperty("spring.datasource.password", "${DB_PASSWORD}")
        .withProperty("medicare.jwt.secret", "${JWT_SECRET}");

    @Test void listsAllMissingVariables() {
        var error = assertThrows(IllegalStateException.class, () -> MediCareApplication.validateConfiguration(env));
        assertEquals("Missing or blank configuration: DB_USERNAME, DB_PASSWORD, JWT_SECRET", error.getMessage());
    }

    @Test void acceptsDefaultUrlButRejectsBlankOverrides() {
        env.setProperty("DB_USERNAME", "synthetic");
        env.setProperty("DB_PASSWORD", java.util.UUID.randomUUID().toString());
        env.setProperty("JWT_SECRET", Base64.getEncoder().encodeToString(new byte[32]));
        MediCareApplication.validateConfiguration(env);
        env.setProperty("DB_URL", " ");
        env.setProperty("DB_PASSWORD", "");
        var error = assertThrows(IllegalStateException.class, () -> MediCareApplication.validateConfiguration(env));
        assertTrue(error.getMessage().contains("DB_URL"));
        assertTrue(error.getMessage().contains("DB_PASSWORD"));
    }

    @Test void malformedAndShortKeysFailWithoutEchoingValues() {
        env.setProperty("DB_USERNAME", "synthetic");
        env.setProperty("DB_PASSWORD", java.util.UUID.randomUUID().toString());
        for (String key : new String[]{"bad-key!", "YWJj"}) {
            env.setProperty("JWT_SECRET", key);
            var error = assertThrows(IllegalStateException.class, () -> MediCareApplication.validateConfiguration(env));
            assertTrue(error.getMessage().contains("JWT_SECRET"));
            assertFalse(error.getMessage().contains(key));
            assertNull(error.getCause());
        }
    }
}
