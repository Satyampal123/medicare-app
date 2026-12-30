package com.medicare.inventory.api;

import com.medicare.inventory.api.AdminInventoryDtos.Response;
import com.medicare.inventory.application.AdminInventoryService;
import com.medicare.common.error.ApiErrors;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.medicare.common.error.ApiErrorCode;
import com.medicare.common.error.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Administration")
@RestController
public class AdminInventoryController {
    private final AdminInventoryService inventory;

    public AdminInventoryController(AdminInventoryService inventory) {
        this.inventory = inventory;
    }

    @Operation(summary = "Adjust medicine stock", description = "ADMIN only. Apply a signed change in packs against the current medicine version.",
            security = @SecurityRequirement(name = "bearerAuth"),
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = AdminInventoryDtos.Adjustment.class))))
    @ApiResponses({
        @ApiResponse(responseCode = "201", description = "Stock adjusted and movement created",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = Response.class))),
        @ApiResponse(responseCode = "400", description = "Invalid input",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "401", description = "Missing or invalid credentials",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "403", description = "ADMIN role required",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "404", description = "Medicine missing",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "409", description = "Stale or exhausted version, insufficient stock or stock overflow",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "415", description = "Expected JSON",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "500", description = "Unexpected server error",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class)))
    })
    @PostMapping(value = "/api/v1/admin/medicines/{id:[0-9]+}/adjustments", consumes = "application/json")
    @ResponseStatus(HttpStatus.CREATED)
    public Response adjust(
            @Parameter(schema = @Schema(type = "integer", format = "int64", minimum = "1", maximum = "9223372036854775807"))
            @PathVariable String id, @RequestBody byte[] body) {
        long medicineId;
        try {
            medicineId = Long.parseLong(id);
        } catch (NumberFormatException overflow) {
            throw new ApiException(ApiErrorCode.INVALID_INPUT);
        }
        if (medicineId <= 0) throw new ApiException(ApiErrorCode.INVALID_INPUT);
        return inventory.adjust(medicineId, AdminInventoryDtos.Adjustment.parse(body));
    }
}
