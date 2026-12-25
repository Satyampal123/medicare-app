package com.medicare.catalog.api;

public final class CategoryDtos {
    private CategoryDtos() {}

    public record Summary(long id, String name) {}
}
