package com.medicare.catalog.api;

import com.medicare.catalog.api.MedicineDtos.Detail;
import com.medicare.catalog.api.MedicineDtos.Summary;
import com.medicare.catalog.application.MedicineQueryService;
import com.medicare.common.api.PageResponse;
import com.medicare.common.api.Pagination;
import com.medicare.common.error.ApiErrorCode;
import com.medicare.common.error.ApiException;
import com.medicare.common.error.ApiErrors;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Medicines")
@RestController
public class MedicineController {
    private final MedicineQueryService medicines;

    public MedicineController(MedicineQueryService medicines) {
        this.medicines = medicines;
    }

    @Operation(summary = "Search active medicines by name or manufacturer",
            description = "Optional search and category filters apply together. Results sort by name then ID ascending.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Page of matching medicines, possibly empty", useReturnTypeSchema = true),
        @ApiResponse(responseCode = "400", description = "Invalid input",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "401", description = "Invalid or expired credentials",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "500", description = "Unexpected server error",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class)))
    })
    @GetMapping("/api/v1/medicines")
    public PageResponse<Summary> list(
            @Parameter(description = "Zero-based page. The offset must fit a signed 32-bit integer.",
                    schema = @Schema(type = "integer", minimum = "0", defaultValue = "0"))
            @RequestParam(required = false) String page,
            @Parameter(description = "Items per page",
                    schema = @Schema(type = "integer", minimum = "1", maximum = "100", defaultValue = "20"))
            @RequestParam(required = false) String size,
            @Parameter(description = "Case-insensitive literal substring of name or manufacturer. Surrounding whitespace is removed. Blank values are invalid.",
                    schema = @Schema(minLength = 1))
            @RequestParam(required = false) String q,
            @Parameter(description = "Positive decimal category ID. An unknown ID returns an empty page.",
                    schema = @Schema(type = "integer", format = "int64", minimum = "1"))
            @RequestParam(required = false) String categoryId) {
        var errors = new TreeMap<String, String>();
        String term = q == null ? null : q.strip();
        if (term != null && term.isEmpty()) errors.put("q", "Invalid value");
        Long id = positiveId(categoryId);
        if (categoryId != null && id == null) errors.put("categoryId", "Invalid value");
        if (!errors.isEmpty()) throw new ApiException(ApiErrorCode.INVALID_INPUT, errors);

        var pagination = Pagination.parse(page, size);
        return medicines.list(pagination.page(), pagination.size(), term, id);
    }

    @Operation(summary = "Get active medicine details")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Medicine details", useReturnTypeSchema = true),
        @ApiResponse(responseCode = "400", description = "Zero or overflowing medicine ID",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "401", description = "Invalid or expired credentials",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "404", description = "Medicine missing or inactive",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class))),
        @ApiResponse(responseCode = "500", description = "Unexpected server error",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrors.Problem.class)))
    })
    @GetMapping("/api/v1/medicines/{id:[0-9]+}")
    public Detail detail(@Parameter(description = "Positive medicine ID", required = true,
            schema = @Schema(type = "integer", format = "int64", minimum = "1")) @PathVariable String id) {
        Long medicineId = positiveId(id);
        if (medicineId == null) throw new ApiException(ApiErrorCode.INVALID_INPUT, Map.of("id", "Invalid value"));
        return medicines.detail(medicineId);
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
