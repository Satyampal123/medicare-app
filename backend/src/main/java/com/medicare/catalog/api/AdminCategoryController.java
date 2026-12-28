package com.medicare.catalog.api;

import com.medicare.catalog.api.AdminCategoryDtos.Create;
import com.medicare.catalog.api.AdminCategoryDtos.Response;
import com.medicare.catalog.api.AdminCategoryDtos.Update;
import com.medicare.catalog.application.AdminCategoryService;
import com.medicare.common.api.PageResponse;
import com.medicare.common.api.Pagination;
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
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Administration")
@RestController
public class AdminCategoryController {
    private final AdminCategoryService categories;

    public AdminCategoryController(AdminCategoryService categories) {
        this.categories = categories;
    }

    @Operation(summary = "Edit a category", description = "ADMIN only. Supply version and at least one of name or active. "
            + "Active medicines block deactivation. Unchanged values preserve the version.",
            security = @SecurityRequirement(name = "bearerAuth"))
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Current category", useReturnTypeSchema = true),
        @ApiResponse(responseCode = "400", description = "Invalid input",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "401", description = "Missing or invalid credentials",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "403", description = "ADMIN role required",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "404", description = "Category not found",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "409", description = "Stale version, duplicate name or active medicine references",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "415", description = "Expected JSON",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "500", description = "Unexpected server error",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class)))
    })
    @PatchMapping(value = "/api/v1/admin/categories/{id:[0-9]+}", consumes = "application/json")
    public Response update(@Parameter(required = true, schema = @Schema(type = "integer", format = "int64", minimum = "1"))
                           @PathVariable long id, @RequestBody Update request) {
        if (id <= 0) throw new ApiException(ApiErrorCode.INVALID_INPUT, Map.of("id", "Invalid value"));
        return categories.update(id, request);
    }

    @Operation(summary = "Create a category", description = "ADMIN only. Creates an active category with a unique name.",
            security = @SecurityRequirement(name = "bearerAuth"))
    @ApiResponses({
        @ApiResponse(responseCode = "201", description = "Category created", useReturnTypeSchema = true),
        @ApiResponse(responseCode = "400", description = "Invalid input",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "401", description = "Missing or invalid credentials",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "403", description = "ADMIN role required",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "409", description = "Category name already in use",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "415", description = "Expected JSON",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "500", description = "Unexpected server error",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class)))
    })
    @PostMapping(value = "/api/v1/admin/categories", consumes = "application/json")
    @ResponseStatus(HttpStatus.CREATED)
    public Response create(@Valid @RequestBody Create request) {
        return categories.create(request.name());
    }

    @Operation(summary = "List categories for administrators",
            description = "ADMIN only. Returns active and inactive categories ordered by name then ID ascending.",
            security = @SecurityRequirement(name = "bearerAuth"))
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Page of categories", useReturnTypeSchema = true),
        @ApiResponse(responseCode = "400", description = "Invalid input",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "401", description = "Invalid or expired credentials",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "403", description = "ADMIN role required",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "500", description = "Unexpected server error",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class)))
    })
    @GetMapping("/api/v1/admin/categories")
    public PageResponse<Response> list(
            @Parameter(description = "Filter by activity. Omit to include both states.", schema = @Schema(type = "boolean"))
            @RequestParam(required = false) String active,
            @Parameter(description = "Zero-based page. The offset must fit a signed 32-bit integer.",
                    schema = @Schema(type = "integer", minimum = "0", defaultValue = "0"))
            @RequestParam(required = false) String page,
            @Parameter(description = "Items per page",
                    schema = @Schema(type = "integer", minimum = "1", maximum = "100", defaultValue = "20"))
            @RequestParam(required = false) String size) {
        var pagination = Pagination.parse(page, size);
        if (active != null && !"true".equals(active) && !"false".equals(active)) {
            throw new ApiException(ApiErrorCode.INVALID_INPUT, Map.of("active", "Invalid value"));
        }
        return categories.list(pagination.page(), pagination.size(), active == null ? null : Boolean.valueOf(active));
    }
}
