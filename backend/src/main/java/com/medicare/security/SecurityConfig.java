package com.medicare.security;

import com.medicare.common.error.ApiErrors;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.AuthenticationEntryPoint;

@Configuration
public class SecurityConfig {
    @Bean
    PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(12); }

    @Bean
    SecurityFilterChain api(HttpSecurity http, JwtService tokens, ApiErrors errors) throws Exception {
        AuthenticationEntryPoint unauthorized = (request, response, exception) -> {
            response.setHeader("WWW-Authenticate", "Bearer");
            errors.write(response, 401);
        };
        // Only explicit Authorization headers authenticate requests. No cookies or HTTP Basic.
        return http.csrf(csrf -> csrf.disable())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .requestCache(c -> c.disable())
            .logout(l -> l.disable())
            .authorizeHttpRequests(a -> a
                .requestMatchers(HttpMethod.GET, "/v3/api-docs", "/v3/api-docs/**",
                    "/swagger-ui/**", "/swagger-ui.html").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/auth/register", "/api/v1/auth/login").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/v1/admin/me").hasRole("ADMIN")
                .requestMatchers(HttpMethod.GET, "/api/v1/auth/me").authenticated()
                .requestMatchers(HttpMethod.POST, "/api/v1/auth/logout").authenticated()
                .requestMatchers(HttpMethod.GET, "/api/v1/categories", "/api/v1/medicines",
                    "/api/v1/medicines/{id:[0-9]+}").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/v1/admin/categories", "/api/v1/admin/medicines",
                    "/api/v1/admin/medicines/{id:[0-9]+}/movements").hasRole("ADMIN")
                .requestMatchers(HttpMethod.POST, "/api/v1/admin/categories", "/api/v1/admin/medicines",
                    "/api/v1/admin/medicines/{id:[0-9]+}/adjustments").hasRole("ADMIN")
                .requestMatchers(HttpMethod.PATCH, "/api/v1/admin/categories/{id:[0-9]+}",
                    "/api/v1/admin/medicines/{id:[0-9]+}").hasRole("ADMIN")
                    .requestMatchers(HttpMethod.GET, "/api/v1/cart").hasRole("CUSTOMER")
                    .requestMatchers(HttpMethod.PUT, "/api/v1/cart/items/{medicineId}").hasRole("CUSTOMER")
                    .requestMatchers(HttpMethod.DELETE, "/api/v1/cart/items/{medicineId}").hasRole("CUSTOMER")
                .anyRequest().denyAll())
            .exceptionHandling(e -> e.authenticationEntryPoint(unauthorized)
                .accessDeniedHandler((req, res, ex) -> errors.write(res, 403)))
            .oauth2ResourceServer(r -> r.authenticationEntryPoint(unauthorized)
                .accessDeniedHandler((req, res, ex) -> errors.write(res, 403))
                .jwt(j -> j.decoder(tokens.decoder()).jwtAuthenticationConverter(tokens::authenticate)))
            .build();
    }
}
