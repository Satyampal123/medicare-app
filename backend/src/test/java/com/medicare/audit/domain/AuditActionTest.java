package com.medicare.audit.domain;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashSet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class AuditActionTest {
    @Test
    void hasExactlyElevenActionsWithUniqueCodes() {
        assertEquals(11, AuditAction.values().length);
        var codes = new HashSet<String>();
        for (AuditAction action : AuditAction.values()) {
            assertTrue(codes.add(action.code()), action.name());
        }
    }

    @ParameterizedTest
    @CsvSource({
        "CATEGORY_CREATED, CATEGORY",
        "CATEGORY_RENAMED, CATEGORY",
        "CATEGORY_ACTIVATED, CATEGORY",
        "CATEGORY_DEACTIVATED, CATEGORY",
        "MEDICINE_CREATED, MEDICINE",
        "MEDICINE_METADATA_UPDATED, MEDICINE",
        "MEDICINE_PRICE_CHANGED, MEDICINE",
        "MEDICINE_ACTIVATED, MEDICINE",
        "MEDICINE_DEACTIVATED, MEDICINE",
        "STOCK_INCREASED, MEDICINE",
        "STOCK_DECREASED, MEDICINE"
    })
    void preservesExpectedCodeAndTargetInAuditEvent(String code, String targetType) {
        AuditAction action = AuditAction.valueOf(code);
        assertEquals(code, action.code());
        assertEquals(targetType, action.targetType());
        assertTrue(action.code().length() <= 80);
        assertTrue(action.targetType().length() <= 40);

        AuditEvent event = new AuditEvent(null, action.code(), action.targetType(), 42L, "SUCCESS", "req-1");
        assertEquals(action.code(), event.action());
        assertEquals(action.targetType(), event.targetType());
    }
}
