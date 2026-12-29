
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

    // List and search active medicines
    @Operation(summary = "List and search active medicines")
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Paginated active medicines matching optional search and category filters",
                    useReturnTypeSchema = true
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "Invalid input",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrors.Problem.class)
                    )
            ),
            @ApiResponse(
                    responseCode = "401",
                    description = "Invalid or expired credentials",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrors.Problem.class)
                    )
            ),
            @ApiResponse(
                    responseCode = "500",
                    description = "Unexpected server error",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrors.Problem.class)
                    )
            )
    })
    @GetMapping("/api/v1/medicines")
    public PageResponse<Summary> list(

            @Parameter(
                    description = "Zero-based page",
                    schema = @Schema(type = "integer", minimum = "0", defaultValue = "0")
            )
            @RequestParam(required = false) String page,

            @Parameter(
                    description = "Items per page",
                    schema = @Schema(
                            type = "integer",
                            minimum = "1",
                            maximum = "100",
                            defaultValue = "20"
                    )
            )
            @RequestParam(required = false) String size,

            @Parameter(
                    description = "Case-insensitive substring search by medicine name or manufacturer"
            )
            @RequestParam(required = false) String q,

            @Parameter(
                    description = "Filter by category ID",
                    schema = @Schema(type = "integer", minimum = "1")
            )
            @RequestParam(required = false) String categoryId
    ) {

        var errors = new TreeMap<String, String>();

        String search = null;

        if (q != null) {
            search = q.trim();

            if (search.isEmpty() || search.length() > 100) {
                errors.put("q", "Must contain 1 to 100 characters");
            }
        }

        Long category = null;

        if (categoryId != null) {
            try {
                category = Long.valueOf(categoryId);

                if (category <= 0) {
                    errors.put("categoryId", "Must be a positive integer");
                }

            } catch (NumberFormatException exception) {
                errors.put("categoryId", "Must be a positive integer");
            }
        }

        if (!errors.isEmpty()) {
            throw new ApiException(ApiErrorCode.INVALID_INPUT, errors);
        }

        var pagination = Pagination.parse(page, size);

        return medicines.list(
                pagination.page(),
                pagination.size(),
                search,
                category
        );
    }

    // Get medicine details by ID

    @Operation(summary = "Get medicine details by ID")
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Medicine details retrieved successfully",
                    useReturnTypeSchema = true
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "Invalid medicine ID",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrors.Problem.class)
                    )
            ),
            @ApiResponse(
                    responseCode = "401",
                    description = "Invalid or expired credentials",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrors.Problem.class)
                    )
            ),
            @ApiResponse(
                    responseCode = "404",
                    description = "Medicine not found or inactive",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ApiErrors.Problem.class)
                    )
            )
    })

    @GetMapping("/api/v1/medicines/{id}")
    public Detail getById(@PathVariable("id") String id) {

        long medicineId;

        try {
            medicineId = Long.parseLong(id);

        } catch (NumberFormatException exception) {
            throw new ApiException(
                    ApiErrorCode.INVALID_INPUT,
                    Map.of("id", "Must be a positive integer")
            );
        }

        if (medicineId <= 0) {
            throw new ApiException(
                    ApiErrorCode.INVALID_INPUT,
                    Map.of("id", "Must be a positive integer")
            );
        }

        return medicines.getById(medicineId);
    }
}
