package com.medicare.auth.application;

import com.medicare.auth.api.AuthDtos.*;
import com.medicare.auth.domain.User;
import com.medicare.auth.persistence.UserRepository;
import com.medicare.security.JwtService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.nio.charset.StandardCharsets;

@Service
public class AuthService {
    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final JwtService tokens;
    private final EntityManager em;
    private final String dummy;

    public AuthService(UserRepository users, PasswordEncoder passwords, JwtService tokens, EntityManager em) {
        this.users = users;
        this.passwords = passwords;
        this.tokens = tokens;
        this.em = em;
        this.dummy = passwords.encode(java.util.UUID.randomUUID().toString());
    }

    private void checkLength(String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("Password exceeds BCrypt limit");
        }
    }

    @Transactional
    public Profile register(Registration request) {
        checkLength(request.password());
        var user = new User(request.name().strip(), request.email(), passwords.encode(request.password()));
        return Profile.of(users.saveAndFlush(user));
    }

    public Access login(Login request) {
        checkLength(request.password());
        var user = users.findByEmail(request.email());
        boolean valid = passwords.matches(request.password(), user.map(User::passwordHash).orElse(dummy));
        if (!valid || user.isEmpty() || !user.get().active()) {
            throw new BadCredentialsException("Invalid credentials");
        }
        return tokens.issue(user.get());
    }

    @Transactional
    public void logout(User principal) {
        var current = users.findById(principal.id()).orElseThrow();
        em.lock(current, LockModeType.OPTIMISTIC_FORCE_INCREMENT);
    }
}
