package com.medicare.catalog.api;

import com.medicare.catalog.api.MedicineDtos.Summary;
import com.medicare.catalog.application.MedicineQueryService;
import com.medicare.common.api.PageResponse;
import com.medicare.common.api.Pagination;
import com.medicare.common.error.ApiErrorCode;
import com.medicare.common.error.ApiException;
import java.util.TreeMap;
import com.medicare.common.error.ApiErrors;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Medicines")
@RestController
public class MedicineController {
    private final MedicineQueryService medicines;

    public MedicineController(MedicineQueryService medicines) {
        this.medicines = medicines;
    }

    @Operation(summary = "List active medicines by name and ID")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Page of medicines. Supplying q or categoryId currently returns 400.", useReturnTypeSchema = true),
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
            @Parameter(hidden = true) @RequestParam(required = false) String q,
            @Parameter(hidden = true) @RequestParam(required = false) String categoryId) {
        var errors = new TreeMap<String, String>();
        if (q != null) errors.put("q", "Unsupported parameter");
        if (categoryId != null) errors.put("categoryId", "Unsupported parameter");
        if (!errors.isEmpty()) throw new ApiException(ApiErrorCode.INVALID_INPUT, errors);

        var pagination = Pagination.parse(page, size);
        return medicines.list(pagination.page(), pagination.size());
    }
}
