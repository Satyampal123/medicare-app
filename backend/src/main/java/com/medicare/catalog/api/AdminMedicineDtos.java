package com.medicare.catalog.api;

import io.swagger.v3.oas.annotations.media.Schema;

public final class AdminMedicineDtos {
    private AdminMedicineDtos() {}

    @Schema(name = "AdminMedicine", description = "Administrative medicine record with exact stock in packs")
    public record Response(
            long id, long categoryId, String categoryName, String sku, String name,
            String manufacturer, String pack, String description,
            @Schema(description = "Currently always null", types = {"string", "null"}) String imageUrl,
            @Schema(description = "INR string with two decimal places", example = "45.50") String price,
            int stock, boolean requiresPrescription, boolean active, long version) {}
}
