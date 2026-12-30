package com.medicare.cart.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.List;

public final class CartDtos {
    private CartDtos() {}

    public record ChangeItem(@NotNull @Min(1) @Max(99) Integer quantity,
                             @NotNull @Min(0) Long cartVersion) {}

    @Schema(name = "CartQuote")
    public record Quote(long cartVersion, List<Line> lines, String total,
                        boolean requiresPrescription, boolean canCheckout, List<Issue> issues) {}

    public record Line(long medicineId, String name, String manufacturer, String pack,
                       int quantity, String unitPrice, String subtotal, boolean available,
                       boolean requiresPrescription) {}

    public record Issue(String code, long medicineId) {}
}
