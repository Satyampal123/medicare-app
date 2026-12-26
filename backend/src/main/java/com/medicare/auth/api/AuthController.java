package com.medicare.auth.api;

import com.medicare.auth.api.AuthDtos.*;
import com.medicare.auth.application.AuthService;
import com.medicare.auth.domain.User;
import com.medicare.common.error.ApiErrors;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Authentication")
@RestController
@RequestMapping("/api/v1")
public class AuthController {
    private final AuthService service;
    public AuthController(AuthService service) { this.service = service; }

    @Operation(summary = "Register a customer account")
    @ApiResponses({
        @ApiResponse(responseCode = "201", description = "Customer created. Log in separately.", useReturnTypeSchema = true),
        @ApiResponse(responseCode = "400", description = "Invalid input",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "401", description = "Invalid or expired credentials",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "409", description = "Email already registered",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "415", description = "Expected JSON",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "500", description = "Unexpected server error",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class)))
    })
    @PostMapping("/auth/register")
    @ResponseStatus(HttpStatus.CREATED)
    public Profile register(@Valid @RequestBody Registration registration) {
        return service.register(registration);
    }

    @Operation(summary = "Log in as a customer or administrator")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Access token valid for 15 minutes and current profile", useReturnTypeSchema = true),
        @ApiResponse(responseCode = "400", description = "Invalid input",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "401", description = "Invalid or expired credentials",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "415", description = "Expected JSON",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "500", description = "Unexpected server error",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class)))
    })
    @PostMapping("/auth/login")
    public Access login(@Valid @RequestBody Login login) {
        return service.login(login);
    }

    @Operation(summary = "Get the authenticated account profile", security = @SecurityRequirement(name = "bearerAuth"))
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Current profile", useReturnTypeSchema = true),
        @ApiResponse(responseCode = "401", description = "Invalid or expired credentials",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "500", description = "Unexpected server error",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class)))
    })
    @GetMapping({"/auth/me", "/admin/me"})
    public Profile me(@Parameter(hidden = true) @AuthenticationPrincipal User user) { return Profile.of(user); }

    @Operation(summary = "Revoke all access tokens for this account", security = @SecurityRequirement(name = "bearerAuth"))
    @ApiResponses({
        @ApiResponse(responseCode = "204", description = "Logged out", content = @Content),
        @ApiResponse(responseCode = "401", description = "Invalid or expired credentials",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "500", description = "Unexpected server error",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class)))
    })
    @PostMapping("/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@Parameter(hidden = true) @AuthenticationPrincipal User user) { service.logout(user); }
}
