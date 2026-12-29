
package com.medicare.catalog.api;

import io.swagger.v3.oas.annotations.media.Schema;

public final class MedicineDtos {
    private MedicineDtos() {}

    @Schema(name = "MedicineSummary", description = "Public medicine card")
    public record Summary(
            long id,
            long categoryId,
            String sku,
            String name,
            String manufacturer,
            String pack,
            @Schema(description = "Currently always null", types = {"string", "null"})
            String imageUrl,
            @Schema(description = "INR decimal string", example = "80.00")
            String price,
            @Schema(description = "True when stock is positive")
            boolean inStock,
            boolean requiresPrescription
    ) {}

    @Schema(name = "MedicineDetail", description = "Public medicine details")
    public record Detail(
            long id,
            long categoryId,
            String sku,
            String name,
            String manufacturer,
            String pack,
            String description,
            @Schema(description = "Currently always null", types = {"string", "null"})
            String imageUrl,
            @Schema(description = "INR decimal string", example = "80.00")
            String price,
            boolean inStock,
            boolean requiresPrescription
    ) {}
}
