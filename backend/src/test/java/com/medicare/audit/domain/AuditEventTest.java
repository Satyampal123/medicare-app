package com.medicare.audit.domain;

import static org.junit.jupiter.api.Assertions.*;

import com.medicare.auth.domain.User;
import java.lang.reflect.Modifier;
import org.hibernate.annotations.Immutable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AuditEventTest {
    private final User actor = new User("Operator", "operator@example.test", null);

    @Test
    void capturesEventMetadata() {
        AuditEvent event = new AuditEvent(actor, "STOCK_ADJUST", "MEDICINE", 42L, "SUCCESS", "req-1");
        assertSame(actor, event.actor());
        assertEquals("STOCK_ADJUST", event.action());
        assertEquals("MEDICINE", event.targetType());
        assertEquals(42L, event.targetId());
        assertEquals("SUCCESS", event.outcome());
        assertEquals("req-1", event.correlationId());
    }

    @Test
    void allowsMissingActorAndTargetIdIndependently() {
        assertNull(new AuditEvent(null, "READ", "MEDICINE", 1L, "DENIED", "req-2").actor());
        assertNull(new AuditEvent(actor, "CREATE", "MEDICINE", null, "FAILED", "req-3").targetId());
    }

    @Test
    void acceptsMaximumLengths() {
        AuditEvent event = new AuditEvent(null, "a".repeat(80), "t".repeat(40), null,
                "o".repeat(32), "c".repeat(64));
        assertEquals(80, event.action().length());
        assertEquals(40, event.targetType().length());
        assertEquals(32, event.outcome().length());
        assertEquals(64, event.correlationId().length());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3})
    void rejectsInvalidMetadata(int field) {
        String[] fields = {"READ", "MEDICINE", "SUCCESS", "req-1"};
        int[] limits = {80, 40, 32, 64};
        for (String invalid : new String[]{null, "", " \t", "x".repeat(limits[field] + 1),
                "header.payload.signature", "key=value", "raw request"}) {
            fields[field] = invalid;
            assertThrows(IllegalArgumentException.class,
                    () -> new AuditEvent(actor, fields[0], fields[1], null, fields[2], fields[3]));
        }
    }

    @Test
    void exposesOnlyReadAccessors() {
        assertTrue(AuditEvent.class.isAnnotationPresent(Immutable.class));
        for (var method : AuditEvent.class.getDeclaredMethods()) {
            if (Modifier.isPublic(method.getModifiers())) {
                assertEquals(0, method.getParameterCount(), method.getName());
                assertNotEquals(void.class, method.getReturnType(), method.getName());
            }
        }
    }
}
