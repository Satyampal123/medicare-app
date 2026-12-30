package com.medicare.inventory.api;

import com.medicare.common.api.PageResponse;
import com.medicare.common.api.Pagination;
import com.medicare.inventory.api.AdminInventoryDtos.Movement;
import com.medicare.inventory.api.AdminInventoryDtos.Response;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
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
        return inventory.adjust(medicineId(id), AdminInventoryDtos.Adjustment.parse(body));
    }

    private static long medicineId(String id) {
        long medicineId;
        try {
            medicineId = Long.parseLong(id);
        } catch (NumberFormatException overflow) {
            throw new ApiException(ApiErrorCode.INVALID_INPUT);
        }
        if (medicineId <= 0) throw new ApiException(ApiErrorCode.INVALID_INPUT);
        return medicineId;
    }

    @Operation(summary = "List inventory movements",
            description = "ADMIN only. Newest first by createdAt then ID, including inactive medicines. "
                    + "New movements can shift pages between requests. Unknown parameters are ignored.",
            security = @SecurityRequirement(name = "bearerAuth"),
            parameters = {
                @Parameter(name = "page", in = ParameterIn.QUERY, description = "Zero-based. Offset must fit int32.",
                        schema = @Schema(type = "integer", format = "int32", minimum = "0", defaultValue = "0")),
                @Parameter(name = "size", in = ParameterIn.QUERY, description = "Items per page",
                        schema = @Schema(type = "integer", format = "int32", minimum = "1", maximum = "100", defaultValue = "20"))
            })
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Inventory history", useReturnTypeSchema = true),
        @ApiResponse(responseCode = "400", description = "Invalid input",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "401", description = "Missing or invalid credentials",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "403", description = "ADMIN role required",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "404", description = "Medicine missing",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "500", description = "Unexpected server error",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class)))
    })
    @GetMapping("/api/v1/admin/medicines/{id:[0-9]+}/movements")
    public PageResponse<Movement> history(
            @Parameter(schema = @Schema(type = "integer", format = "int64", minimum = "1", maximum = "9223372036854775807"))
            @PathVariable String id, HttpServletRequest request) {
        long medicineId = medicineId(id);
        var pagination = Pagination.parse(single(request, "page"), single(request, "size"));
        return inventory.history(medicineId, pagination.page(), pagination.size());
    }

    private static String single(HttpServletRequest request, String name) {
        String[] values = request.getParameterValues(name);
        if (values == null) return null;
        if (values.length != 1) {
            throw new ApiException(ApiErrorCode.INVALID_INPUT, Map.of(name, "Invalid value"));
        }
        return values[0];
    }
}
