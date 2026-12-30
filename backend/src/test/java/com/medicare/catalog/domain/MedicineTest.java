package com.medicare.catalog.domain;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class MedicineTest {
    private final Category category = new Category("Nutrition");

    private Medicine medicine(BigDecimal price) {
        return new Medicine(category, " A1 ", " Vitamins ", "Lab", "Box", "Details", null, price, false);
    }

    @Test
    void startsActiveWithNoStock() {
        Medicine item = medicine(BigDecimal.TEN);
        assertSame(category, item.category());
        assertEquals("A1", item.sku());
        assertEquals("Vitamins", item.name());
        assertNull(item.imageKey());
        assertFalse(item.requiresPrescription());
        assertTrue(item.active());
        assertEquals(0, item.stock());
    }

    @Test
    void requiresCategory() {
        assertThrows(IllegalArgumentException.class, () ->
                new Medicine(null, "A", "B", "C", "D", "E", null, BigDecimal.ONE, false));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3, 4})
    void rejectsMissingAndOversizedText(int field) {
        String[] values = {"SKU", "Name", "Lab", "Pack", "Description"};
        int[] limits = {64, 160, 160, 100, 65535};
        for (String invalid : new String[]{null, "", " \t ", "x".repeat(limits[field] + 1)}) {
            values[field] = invalid;
            assertThrows(IllegalArgumentException.class, () -> new Medicine(category, values[0], values[1],
                    values[2], values[3], values[4], null, BigDecimal.ONE, false));
        }
    }

    @Test
    void enforcesUtf8ByteLimitAndImageKeyLength() {
        Medicine item = medicine(BigDecimal.ONE);
        String full = "€".repeat(21845);
        item.updateDetails(category, "A", "B", "C", full, "k".repeat(255), BigDecimal.ONE, false);
        assertThrows(IllegalArgumentException.class, () ->
                item.updateDetails(category, "A", "B", "C", full + "x", null, BigDecimal.ONE, false));
        assertThrows(IllegalArgumentException.class, () ->
                item.updateDetails(category, "A", "B", "C", "D", "k".repeat(256), BigDecimal.ONE, false));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"0", "-1", "0.001", "1.000", "10000000000", "1E+12"})
    void rejectsInvalidPrice(String value) {
        assertThrows(IllegalArgumentException.class, () -> medicine(value == null ? null : new BigDecimal(value)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.01", "1", "10.5", "9999999999.99"})
    void storesExactPriceWithTwoDecimals(String value) {
        BigDecimal price = new BigDecimal(value);
        assertEquals(price.setScale(2), medicine(price).price());
    }

    @Test
    void editsPreserveSkuStockAndActivationState() {
        Medicine item = medicine(BigDecimal.ONE);
        item.deactivate();
        Category target = new Category("Supplements");
        item.updateDetails(target, "New", "Maker", "Bottle", "Info", "photo", BigDecimal.TEN, true);
        assertSame(target, item.category());
        assertEquals("New", item.name());
        assertEquals("Maker", item.manufacturer());
        assertEquals("Bottle", item.pack());
        assertEquals("Info", item.description());
        assertEquals("photo", item.imageKey());
        assertEquals(new BigDecimal("10.00"), item.price());
        assertTrue(item.requiresPrescription());
        assertEquals("A1", item.sku());
        assertEquals(0, item.stock());
        assertFalse(item.active());
        item.activate();
        assertTrue(item.active());
    }

    @Test
    void invalidEditLeavesDetailsUnchanged() {
        Medicine item = medicine(BigDecimal.ONE);
        assertThrows(IllegalArgumentException.class, () -> item.updateDetails(new Category("Other"),
                "New", "Maker", "Bottle", "Info", "photo", BigDecimal.ZERO, true));
        assertSame(category, item.category());
        assertEquals("Vitamins", item.name());
        assertNull(item.imageKey());
        assertFalse(item.requiresPrescription());
    }

    @Test
    void adjustsWholePacksWithoutChangingOtherFields() {
        var item = new Medicine(category, "SKU", "Name", "Lab", "Box", "Text", "private/test", BigDecimal.TEN, true);
        item.deactivate();
        item.adjustStock(5);
        assertEquals(5, item.stock());
        item.adjustStock(4);
        assertEquals(9, item.stock());
        item.adjustStock(-2);
        assertEquals(7, item.stock());
        item.adjustStock(-7);
        assertEquals(0, item.stock());
        assertFalse(item.active());
        assertSame(category, item.category());
        assertEquals("SKU", item.sku());
        assertEquals("Name", item.name());
        assertEquals("Lab", item.manufacturer());
        assertEquals("Box", item.pack());
        assertEquals("Text", item.description());
        assertEquals("private/test", item.imageKey());
        assertEquals(new BigDecimal("10.00"), item.price());
        assertTrue(item.requiresPrescription());
        assertEquals(0, item.version());
        assertNull(item.createdAt());
        assertNull(item.updatedAt());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, Integer.MIN_VALUE, 1, Integer.MAX_VALUE})
    void invalidAdjustmentPreservesMaximumStock(int delta) {
        var item = medicine(BigDecimal.ONE);
        assertThrows(IllegalArgumentException.class, () -> item.adjustStock(-1));
        assertEquals(0, item.stock());
        item.adjustStock(Integer.MAX_VALUE);
        assertThrows(IllegalArgumentException.class, () -> item.adjustStock(delta));
        assertEquals(Integer.MAX_VALUE, item.stock());
        item.adjustStock(-Integer.MAX_VALUE);
        assertEquals(0, item.stock());
        assertTrue(item.active());
    }
}
