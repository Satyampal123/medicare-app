package com.medicare.catalog.domain;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class CategoryTest {
    @Test
    void startsActiveAndAllowsControlledChanges() {
        Category category = new Category("  Nutrition  ");
        assertEquals("Nutrition", category.name());
        assertTrue(category.active());
        category.deactivate();
        assertFalse(category.active());
        category.rename(" Vitamins ");
        assertEquals("Vitamins", category.name());
        assertFalse(category.active());
        category.activate();
        assertTrue(category.active());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t\n", "\u2003"})
    void rejectsMissingNamesWithoutChangingExistingName(String invalid) {
        assertThrows(IllegalArgumentException.class, () -> new Category(invalid));
        Category category = new Category("Nutrition");
        assertThrows(IllegalArgumentException.class, () -> category.rename(invalid));
        assertEquals("Nutrition", category.name());
    }

    @Test
    void enforcesCharacterLimitIncludingSupplementaryCharacters() {
        String limit = "a".repeat(99) + "\uD83D\uDC8A";
        Category category = new Category(limit);
        assertThrows(IllegalArgumentException.class, () -> category.rename(limit + "b"));
        assertEquals(limit, category.name());
        assertThrows(IllegalArgumentException.class, () -> new Category("a".repeat(101)));
    }
}
