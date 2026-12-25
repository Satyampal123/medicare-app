package com.medicare;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.core.env.Environment;
import java.util.ArrayList;

@SpringBootApplication
public class MediCareApplication {
    public static void main(String[] args) {
        var app = new SpringApplication(MediCareApplication.class);
        app.addInitializers(context -> validateConfiguration(context.getEnvironment()));
        app.run(args);
    }

    // Check resolved Spring properties before creating the pool or running Flyway.
    static void validateConfiguration(Environment env) {
        var missing = new ArrayList<String>();
        if (absent(env, "spring.datasource.url")) missing.add("DB_URL (or unset for local default)");
        if (absent(env, "spring.datasource.username")) missing.add("DB_USERNAME");
        if (absent(env, "spring.datasource.password")) missing.add("DB_PASSWORD");
        if (absent(env, "medicare.jwt.secret")) missing.add("JWT_SECRET");
        if (!missing.isEmpty()) {
            throw new IllegalStateException("Missing or blank configuration: " + String.join(", ", missing));
        }
        com.medicare.security.JwtService.signingKey(env.getRequiredProperty("medicare.jwt.secret"));
    }

    private static boolean absent(Environment env, String property) {
        try {
            String value = env.getProperty(property);
            return value == null || value.isBlank();
        } catch (IllegalArgumentException unresolvedPlaceholder) {
            return true;
        }
    }
}
