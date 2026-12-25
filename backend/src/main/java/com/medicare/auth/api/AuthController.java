package com.medicare.auth.api;

import com.medicare.auth.api.AuthDtos.*;
import com.medicare.auth.application.AuthService;
import com.medicare.auth.domain.User;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class AuthController {
    private final AuthService service;
    public AuthController(AuthService service) { this.service = service; }

    @PostMapping("/auth/register")
    @ResponseStatus(HttpStatus.CREATED)
    public Profile register(@Valid @RequestBody Registration registration) {
        return service.register(registration);
    }

    @PostMapping("/auth/login")
    public Access login(@Valid @RequestBody Login login) {
        return service.login(login);
    }

    @GetMapping({"/auth/me", "/admin/me"})
    public Profile me(@AuthenticationPrincipal User user) { return Profile.of(user); }

    @PostMapping("/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@AuthenticationPrincipal User user) { service.logout(user); }
}
