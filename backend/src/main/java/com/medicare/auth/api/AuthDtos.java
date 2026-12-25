package com.medicare.auth.api;

import com.medicare.auth.domain.*;
import jakarta.validation.constraints.*;
import java.util.Locale;
import java.time.Instant;

public final class AuthDtos {
    private AuthDtos() {}

    private static String normalize(String email) {
        return email == null ? null : email.strip().toLowerCase(Locale.ROOT);
    }

    public record Registration(@NotBlank @Size(max=100) String name,
                               @NotBlank @Email(regexp=".+@.+\\..+") @Size(max=254) String email,
                               @NotBlank @Size(min=15, max=72) String password) {
        public Registration { email = normalize(email); }
        @Override public String toString() { return "Registration[redacted]"; }
    }

    public record Login(@NotBlank @Email(regexp=".+@.+\\..+") @Size(max=254) String email,
                        @NotBlank @Size(max=72) String password) {
        public Login { email = normalize(email); }
        @Override public String toString() { return "Login[redacted]"; }
    }

    public record Profile(long id, String name, String email, Role role) {
        public static Profile of(User user) {
            return new Profile(user.id(), user.name(), user.email(), user.role());
        }
    }

    public record Access(String accessToken, Instant expiresAt, Profile user) {
        @Override public String toString() { return "Access[redacted]"; }
    }
}
