package com.medicare.catalog.api;

import com.medicare.catalog.api.AdminMedicineDtos.Response;
import com.medicare.catalog.application.AdminMedicineService;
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
import java.util.TreeMap;
import java.net.URI;
import io.swagger.v3.oas.annotations.headers.Header;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Administration")
@RestController
public class AdminMedicineController {
    private final AdminMedicineService medicines;

    public AdminMedicineController(AdminMedicineService medicines) {
        this.medicines = medicines;
    }

    @Operation(summary = "Create a medicine", description = "ADMIN only. Creates an active medicine with zero stock.",
            security = @SecurityRequirement(name = "bearerAuth"),
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = AdminMedicineDtos.Create.class))))
    @ApiResponses({
        @ApiResponse(responseCode = "201", description = "Medicine created",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = Response.class)),
                headers = @Header(name = "Location", description = "Public medicine detail path", schema = @Schema(type = "string"))),
        @ApiResponse(responseCode = "400", description = "Invalid input",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "401", description = "Missing or invalid credentials",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "403", description = "ADMIN role required",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "404", description = "Category missing",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "409", description = "Inactive category or duplicate SKU",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "415", description = "Expected JSON",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "500", description = "Unexpected server error",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class)))
    })
    @PostMapping(value = "/api/v1/admin/medicines", consumes = "application/json")
    public ResponseEntity<Response> create(@RequestBody byte[] body) {
        var created = medicines.create(AdminMedicineDtos.Create.parse(body));
        return ResponseEntity.created(URI.create("/api/v1/medicines/" + created.id())).body(created);
    }

    @Operation(summary = "Edit or change medicine activity", description = "ADMIN only. Send the current version and at least one change. Omit unchanged fields. SKU and stock are immutable here.",
            security = @SecurityRequirement(name = "bearerAuth"),
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = AdminMedicineDtos.Update.class))))
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Updated or unchanged medicine",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = Response.class))),
        @ApiResponse(responseCode = "400", description = "Invalid input",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "401", description = "Missing or invalid credentials",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "403", description = "ADMIN role required",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "404", description = "Medicine or category missing",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "409", description = "Inactive category or stale version",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "415", description = "Expected JSON",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "500", description = "Unexpected server error",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class)))
    })
    @PatchMapping(value = "/api/v1/admin/medicines/{id:[0-9]+}", consumes = "application/json")
    public Response update(
            @Parameter(schema = @Schema(type = "integer", format = "int64", minimum = "1", maximum = "9223372036854775807"))
            @PathVariable String id, @RequestBody byte[] body) {
        Long medicineId = positiveId(id);
        if (medicineId == null) throw new ApiException(ApiErrorCode.INVALID_INPUT);
        return medicines.update(medicineId, AdminMedicineDtos.Update.parse(body));
    }

    @Operation(summary = "List medicines for administrators",
            description = "ADMIN only. Returns active and inactive medicines ordered by name then ID ascending.",
            security = @SecurityRequirement(name = "bearerAuth"))
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Page of medicines", useReturnTypeSchema = true),
        @ApiResponse(responseCode = "400", description = "Invalid input",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "401", description = "Invalid or expired credentials",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "403", description = "ADMIN role required",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "500", description = "Unexpected server error",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class)))
    })
    @GetMapping("/api/v1/admin/medicines")
    public PageResponse<Response> list(
            @Parameter(description = "Case-insensitive literal substring of name or manufacturer. Surrounding whitespace is removed. Blank values are invalid.",
                    schema = @Schema(minLength = 1))
            @RequestParam(required = false) String q,
            @Parameter(description = "Positive decimal category ID. An unknown ID returns an empty page.",
                    schema = @Schema(type = "integer", format = "int64", minimum = "1"))
            @RequestParam(required = false) String categoryId,
            @Parameter(description = "Lowercase true or false only. Omit for both states.", schema = @Schema(type = "boolean"))
            @RequestParam(required = false) String active,
            @Parameter(description = "Lowercase true for active medicines with 0–10 packs, false for inactive medicines or more than 10 packs.",
                    schema = @Schema(type = "boolean"))
            @RequestParam(required = false) String lowStock,
            @Parameter(description = "Zero-based page. The offset must fit a signed 32-bit integer.",
                    schema = @Schema(type = "integer", minimum = "0", defaultValue = "0"))
            @RequestParam(required = false) String page,
            @Parameter(description = "Items per page",
                    schema = @Schema(type = "integer", minimum = "1", maximum = "100", defaultValue = "20"))
            @RequestParam(required = false) String size) {
        var errors = new TreeMap<String, String>();
        String term = q == null ? null : q.strip();
        if (term != null && term.isEmpty()) errors.put("q", "Invalid value");
        Long id = positiveId(categoryId);
        if (categoryId != null && id == null) errors.put("categoryId", "Invalid value");
        Boolean activity = flag("active", active, errors);
        Boolean low = flag("lowStock", lowStock, errors);
        if (!errors.isEmpty()) throw new ApiException(ApiErrorCode.INVALID_INPUT, errors);

        var pagination = Pagination.parse(page, size);
        return medicines.list(pagination.page(), pagination.size(), term, id, activity, low);
    }

    private static Boolean flag(String field, String value, java.util.Map<String, String> errors) {
        if (value == null) return null;
        if ("true".equals(value)) return true;
        if ("false".equals(value)) return false;
        errors.put(field, "Invalid value");
        return null;
    }

    private static Long positiveId(String value) {
        if (value == null || !value.matches("[0-9]+")) return null;
        try {
            long id = Long.parseLong(value);
            return id > 0 ? id : null;
        } catch (NumberFormatException overflow) {
            return null;
        }
    }
}
