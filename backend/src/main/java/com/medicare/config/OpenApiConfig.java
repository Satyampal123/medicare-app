package com.medicare.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import java.util.List;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@OpenAPIDefinition(info = @Info(title = "MediCare API", version = "1.0.0",
        description = "Online Medicine Ordering Application API"))
@SecurityScheme(name = "bearerAuth", type = SecuritySchemeType.HTTP, scheme = "bearer",
        bearerFormat = "JWT", description = "Enter the access token returned by login, without the Bearer prefix.")
public class OpenApiConfig {
    @Bean
    OpenApiCustomizer medicareOperations() {
        return api -> {
            api.getPaths().keySet().removeIf(path -> !path.startsWith("/api/v1/"));
            // One MVC method serves both profile paths with different authorization rules.
            var admin = api.getPaths().get("/api/v1/admin/me");
            if (admin != null && admin.getGet() != null) {
                var operation = admin.getGet();
                operation.setOperationId("currentAdmin");
                operation.setTags(List.of("Administration"));
                operation.setSummary("Get the current administrator profile (ADMIN only)");
                operation.getResponses().addApiResponse("403", new ApiResponse()
                        .description("ADMIN role required")
                        .content(operation.getResponses().get("401").getContent()));
            }
            api.getPaths().values().forEach(path -> path.readOperations().forEach(operation ->
                    operation.getResponses().forEach((status, response) -> {
                        response.addHeaderObject("X-Request-ID", new Header()
                                .description("Server-generated request identifier")
                                .schema(new StringSchema().format("uuid")));
                        if ("401".equals(status)) {
                            response.addHeaderObject("WWW-Authenticate", new Header()
                                    .schema(new StringSchema().example("Bearer")));
                        }
                    })));
        };
    }
}
