package com.medicare.audit.persistence;

import static org.junit.jupiter.api.Assertions.*;

import com.medicare.audit.domain.AuditEvent;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.Repository;

class AuditRepositoryContractTest {
    private static final Class<AuditEventRepository> REPOSITORY = AuditEventRepository.class;

    @Test
    void extendsOnlyTheRepositoryMarker() {
        assertTrue(REPOSITORY.isInterface());
        assertFalse(JpaRepository.class.isAssignableFrom(REPOSITORY));
        assertFalse(CrudRepository.class.isAssignableFrom(REPOSITORY));
        var parents = REPOSITORY.getGenericInterfaces();
        assertEquals(1, parents.length);
        var parent = assertInstanceOf(ParameterizedType.class, parents[0]);
        assertEquals(Repository.class, parent.getRawType());
        assertArrayEquals(new Class<?>[]{AuditEvent.class, Long.class}, parent.getActualTypeArguments());
    }

    @Test
    void exposesOnlyTheFiveApprovedQueries() throws NoSuchMethodException {
        var allowed = Set.of(
                REPOSITORY.getMethod("findById", Long.class),
                REPOSITORY.getMethod("existsById", Long.class),
                REPOSITORY.getMethod("findByActorId", Long.class, Pageable.class),
                REPOSITORY.getMethod("findByCorrelationId", String.class, Pageable.class),
                REPOSITORY.getMethod("findByTargetTypeAndTargetId", String.class, Long.class, Pageable.class));
        assertEquals(allowed, Set.of(REPOSITORY.getMethods()));

        for (var method : allowed) {
            assertTrue(Modifier.isAbstract(method.getModifiers()), method.getName());
            if (method.getName().equals("existsById")) {
                assertEquals(boolean.class, method.getReturnType());
            } else {
                var result = assertInstanceOf(ParameterizedType.class, method.getGenericReturnType());
                assertEquals(method.getName().equals("findById") ? Optional.class : Page.class, result.getRawType());
                assertArrayEquals(new Class<?>[]{AuditEvent.class}, result.getActualTypeArguments());
            }
        }
    }
}
