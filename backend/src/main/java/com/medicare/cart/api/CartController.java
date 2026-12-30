
package com.medicare.cart.api;

import com.medicare.auth.domain.User;
import com.medicare.cart.application.CartService;
import com.medicare.common.error.ApiErrorCode;
import com.medicare.common.error.ApiErrors;
import com.medicare.common.error.ApiException;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@Tag(name = "Cart")
@RestController
@RequestMapping("/api/v1/cart")
@SecurityRequirement(name = "bearerAuth")
public class CartController {

    private final CartService service;

    public CartController(CartService service) {
        this.service = service;
    }

    @Operation(summary = "Get the current customer's cart quote")
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Cart retrieved successfully",
                    useReturnTypeSchema = true),
            @ApiResponse(
                    responseCode = "401",
                    description = "Authentication required",
                    content = @Content(schema = @Schema(
                            implementation = ApiErrors.Problem.class))),
            @ApiResponse(
                    responseCode = "403",
                    description = "Customer access required",
                    content = @Content(schema = @Schema(
                            implementation = ApiErrors.Problem.class))),
            @ApiResponse(
                    responseCode = "500",
                    description = "Internal server error",
                    content = @Content(schema = @Schema(
                            implementation = ApiErrors.Problem.class)))
    })
    @GetMapping
    public CartDtos.Quote get(
            @AuthenticationPrincipal User user) {

        return service.get(user);
    }

    @Operation(summary = "Add or replace a cart line")
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Cart updated successfully",
                    useReturnTypeSchema = true),
            @ApiResponse(
                    responseCode = "400",
                    description = "Invalid request",
                    content = @Content(schema = @Schema(
                            implementation = ApiErrors.Problem.class))),
            @ApiResponse(
                    responseCode = "401",
                    description = "Authentication required",
                    content = @Content(schema = @Schema(
                            implementation = ApiErrors.Problem.class))),
            @ApiResponse(
                    responseCode = "403",
                    description = "Customer access required",
                    content = @Content(schema = @Schema(
                            implementation = ApiErrors.Problem.class))),
            @ApiResponse(
                    responseCode = "404",
                    description = "Medicine not found or inactive",
                    content = @Content(schema = @Schema(
                            implementation = ApiErrors.Problem.class))),
            @ApiResponse(
                    responseCode = "409",
                    description = "Cart version conflict",
                    content = @Content(schema = @Schema(
                            implementation = ApiErrors.Problem.class))),
            @ApiResponse(
                    responseCode = "415",
                    description = "Unsupported media type",
                    content = @Content(schema = @Schema(
                            implementation = ApiErrors.Problem.class))),
            @ApiResponse(
                    responseCode = "500",
                    description = "Internal server error",
                    content = @Content(schema = @Schema(
                            implementation = ApiErrors.Problem.class)))
    })
    @PutMapping("/items/{medicineId}")
    public CartDtos.Quote put(
            @AuthenticationPrincipal User user,
            @PathVariable("medicineId") String medicineId,
            @Valid @RequestBody CartDtos.ChangeItem request) {

        return service.put(
                user,
                positiveId(medicineId),
                request);
    }

    @Operation(summary = "Remove a cart line")
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Cart processed successfully",
                    useReturnTypeSchema = true),
            @ApiResponse(
                    responseCode = "400",
                    description = "Invalid medicine ID or cart version",
                    content = @Content(schema = @Schema(
                            implementation = ApiErrors.Problem.class))),
            @ApiResponse(
                    responseCode = "401",
                    description = "Authentication required",
                    content = @Content(schema = @Schema(
                            implementation = ApiErrors.Problem.class))),
            @ApiResponse(
                    responseCode = "403",
                    description = "Customer access required",
                    content = @Content(schema = @Schema(
                            implementation = ApiErrors.Problem.class))),
            @ApiResponse(
                    responseCode = "409",
                    description = "Cart version conflict",
                    content = @Content(schema = @Schema(
                            implementation = ApiErrors.Problem.class))),
            @ApiResponse(
                    responseCode = "500",
                    description = "Internal server error",
                    content = @Content(schema = @Schema(
                            implementation = ApiErrors.Problem.class)))
    })
    @DeleteMapping("/items/{medicineId}")
    public CartDtos.Quote delete(
            @AuthenticationPrincipal User user,
            @PathVariable("medicineId") String medicineId,
            @RequestParam("cartVersion") @Min(0) long cartVersion) {

        if (cartVersion < 0) {
            throw new ApiException(
                    ApiErrorCode.INVALID_INPUT,
                    Map.of("cartVersion",
                            "Must be zero or greater"));
        }

        return service.delete(
                user,
                positiveId(medicineId),
                cartVersion);
    }

    private long positiveId(String value) {

        if (value != null && value.matches("[0-9]+")) {
            try {
                long id = Long.parseLong(value);

                if (id > 0) {
                    return id;
                }

            } catch (NumberFormatException ignored) {
                // Reject values outside the supported long range.
            }
        }

        throw new ApiException(
                ApiErrorCode.INVALID_INPUT,
                Map.of("medicineId",
                        "Must be a positive integer"));
    }
}
