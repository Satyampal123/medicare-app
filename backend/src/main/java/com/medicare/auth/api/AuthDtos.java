package com.medicare.auth.api;

import com.medicare.auth.domain.*;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import java.util.Locale;
import java.time.Instant;

public final class AuthDtos {
    private AuthDtos() {}

    private static String normalize(String email) {
        return email == null ? null : email.strip().toLowerCase(Locale.ROOT);
    }

    @Schema(description = "Customer registration. Roles cannot be supplied.")
    public record Registration(
            @NotBlank @Size(max=100) String name,
            @Schema(format = "email") @NotBlank @Email(regexp=".+@.+\\..+") @Size(max=254) String email,
            @Schema(format = "password", accessMode = Schema.AccessMode.WRITE_ONLY,
                    description = "At least 15 characters and at most 72 UTF-8 bytes")
            @NotBlank @Size(min=15, max=72) String password) {
        public Registration { email = normalize(email); }
        @Override public String toString() { return "Registration[redacted]"; }
    }

    @Schema(description = "Credentials for either account role")
    public record Login(
            @Schema(format = "email") @NotBlank @Email(regexp=".+@.+\\..+") @Size(max=254) String email,
            @Schema(format = "password", accessMode = Schema.AccessMode.WRITE_ONLY,
                    description = "Nonblank password of at most 72 UTF-8 bytes")
            @NotBlank @Size(max=72) String password) {
        public Login { email = normalize(email); }
        @Override public String toString() { return "Login[redacted]"; }
    }

    @Schema(description = "Account identity and server-assigned role")
    public record Profile(long id, String name, String email, Role role) {
        public static Profile of(User user) {
            return new Profile(user.id(), user.name(), user.email(), user.role());
        }
    }

    @Schema(description = "Short-lived JWT and authenticated profile")
    public record Access(@Schema(description = "Bearer token for protected requests") String accessToken,
                         Instant expiresAt, Profile user) {
        @Override public String toString() { return "Access[redacted]"; }
    }
}
