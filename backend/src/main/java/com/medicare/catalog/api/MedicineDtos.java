package com.medicare.catalog.api;

public final class MedicineDtos {
    private MedicineDtos() {}

    public record Summary(long id, long categoryId, String sku, String name, String manufacturer,
                          String pack, String imageUrl, String price, boolean inStock,
                          boolean requiresPrescription) {}
}
