package com.medicare.security;

import com.medicare.auth.api.AuthDtos.*;
import com.medicare.auth.domain.User;
import com.medicare.auth.persistence.UserRepository;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.time.*;
import java.util.*;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.stereotype.Service;

@Service
public class JwtService {
    private static final String ISSUER = "medicare";
    private static final String AUDIENCE = "medicare-api";
    private static final Duration TTL = Duration.ofMinutes(15);
    private final UserRepository users;
    private final JwtEncoder encoder;
    private final JwtDecoder decoder;

    public JwtService(@Value("${medicare.jwt.secret}") String secret, UserRepository users) {
        this.users = users;
        var key = signingKey(secret);
        encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        var verifier = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        verifier.setJwtValidator(new org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator<>(
            new JwtTimestampValidator(Duration.ZERO), new JwtIssuerValidator(ISSUER)));
        decoder = verifier;
    }

    public static SecretKeySpec signingKey(String secret) {
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(secret);
        } catch (IllegalArgumentException malformed) {
            throw new IllegalStateException("JWT_SECRET must be standard Base64");
        }
        try {
            if (bytes.length < 32) throw new IllegalStateException("JWT_SECRET needs at least 32 random bytes");
            return new SecretKeySpec(bytes, "HmacSHA256");
        } finally {
            Arrays.fill(bytes, (byte) 0);
        }
    }

    JwtDecoder decoder() { return decoder; }

    public Access issue(User user) {
        var now = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        var claims = JwtClaimsSet.builder().issuer(ISSUER).audience(List.of(AUDIENCE))
            .subject(user.id().toString()).id(UUID.randomUUID().toString())
            .issuedAt(now).expiresAt(now.plus(TTL)).claim("ver", user.version()).build();
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        var jwt = encoder.encode(JwtEncoderParameters.from(header, claims));
        return new Access(jwt.getTokenValue(), jwt.getExpiresAt(), Profile.of(user));
    }

    UsernamePasswordAuthenticationToken authenticate(Jwt jwt) {
        Instant now = Instant.now();
        if (jwt.getExpiresAt() == null || !jwt.getExpiresAt().isAfter(now)
                || jwt.getIssuedAt() == null || jwt.getIssuedAt().isAfter(now)
                || jwt.getExpiresAt().isAfter(jwt.getIssuedAt().plus(TTL))
                || jwt.getAudience() == null || !jwt.getAudience().contains(AUDIENCE)
                || jwt.getSubject() == null || !jwt.getSubject().matches("[1-9][0-9]{0,18}")) {
            throw invalid();
        }
        long id;
        try { id = Long.parseLong(jwt.getSubject()); }
        catch (NumberFormatException ex) { throw invalid(); }
        User user = users.findById(id).filter(User::active)
            .filter(u -> Long.toString(u.version()).equals(jwt.getClaimAsString("ver")))
            .orElseThrow(JwtService::invalid);
        return UsernamePasswordAuthenticationToken.authenticated(user, null,
            List.of(new SimpleGrantedAuthority("ROLE_" + user.role())));
    }

    private static InvalidBearerTokenException invalid() {
        return new InvalidBearerTokenException("Invalid access token");
    }
}
