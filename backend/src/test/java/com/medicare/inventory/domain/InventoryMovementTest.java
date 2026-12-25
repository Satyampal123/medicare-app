package com.medicare.inventory.domain;

import static org.junit.jupiter.api.Assertions.*;

import com.medicare.auth.domain.User;
import com.medicare.catalog.domain.Category;
import com.medicare.catalog.domain.Medicine;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import org.hibernate.annotations.Immutable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class InventoryMovementTest {
    private final User actor = new User("Operator", "operator@example.test", null);
    private final Medicine medicine = new Medicine(new Category("Nutrition"), "A1", "Vitamins",
            "Lab", "Box", "Details", null, BigDecimal.TEN, false);

    @Test
    void recordsAdjustmentWithoutEditingStock() {
        InventoryMovement entry = new InventoryMovement(medicine, actor, "ADJUSTMENT", 5, 5, " Count ");
        assertSame(medicine, entry.medicine());
        assertSame(actor, entry.actor());
        assertEquals("ADJUSTMENT", entry.kind());
        assertEquals(5, entry.delta());
        assertEquals(5, entry.balance());
        assertEquals("Count", entry.reason());
        assertEquals(0, medicine.stock());
    }

    @Test
    void acceptsRemovalToZeroAndMaximumReasonLength() {
        String reason = "x".repeat(300);
        InventoryMovement entry = new InventoryMovement(medicine, actor, "ADJUSTMENT", -3, 0, reason);
        assertEquals(-3, entry.delta());
        assertEquals(0, entry.balance());
        assertEquals(reason, entry.reason());
    }

    @Test
    void requiresBothReferences() {
        assertThrows(IllegalArgumentException.class,
                () -> new InventoryMovement(null, actor, "ADJUSTMENT", 1, 1, "Count"));
        assertThrows(IllegalArgumentException.class,
                () -> new InventoryMovement(medicine, null, "ADJUSTMENT", 1, 1, "Count"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"adjustment", "SALE", "RESTORE", " ADJUSTMENT"})
    void rejectsUnsupportedKind(String kind) {
        assertThrows(IllegalArgumentException.class,
                () -> new InventoryMovement(medicine, actor, kind, 1, 1, "Count"));
    }

    @Test
    void rejectsZeroDeltaAndNegativeBalance() {
        assertThrows(IllegalArgumentException.class,
                () -> new InventoryMovement(medicine, actor, "ADJUSTMENT", 0, 1, "Count"));
        assertThrows(IllegalArgumentException.class,
                () -> new InventoryMovement(medicine, actor, "ADJUSTMENT", -1, -1, "Count"));
    }

    @Test
    void rejectsInvalidReason() {
        for (String reason : new String[]{null, "", " \t ", "x".repeat(301)}) {
            assertThrows(IllegalArgumentException.class,
                    () -> new InventoryMovement(medicine, actor, "ADJUSTMENT", 1, 1, reason));
        }
    }

    @Test
    void exposesOnlyReadAccessors() {
        assertTrue(InventoryMovement.class.isAnnotationPresent(Immutable.class));
        for (var method : InventoryMovement.class.getDeclaredMethods()) {
            if (Modifier.isPublic(method.getModifiers())) {
                assertEquals(0, method.getParameterCount(), method.getName());
                assertNotEquals(void.class, method.getReturnType(), method.getName());
            }
        }
    }
}
