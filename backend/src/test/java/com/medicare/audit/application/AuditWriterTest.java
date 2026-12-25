package com.medicare.audit.application;

import static com.medicare.audit.domain.AuditAction.CATEGORY_CREATED;
import static com.medicare.common.error.ApiErrorCode.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.medicare.audit.application.AuditContextResolver.AuditContext;
import com.medicare.audit.domain.AuditAction;
import com.medicare.audit.domain.AuditEvent;
import com.medicare.auth.domain.User;
import com.medicare.common.error.ApiErrorCode;
import com.medicare.common.error.ApiException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityNotFoundException;
import jakarta.persistence.PersistenceException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class AuditWriterTest {
    private final AuditContextResolver resolver = mock(AuditContextResolver.class);
    private final EntityManager em = mock(EntityManager.class);
    private final AuditWriter writer = new AuditWriter(resolver, em);
    private final AuditContext context = new AuditContext(7L, UUID.randomUUID());
    private final User actor = mock(User.class);

    @ParameterizedTest
    @EnumSource(AuditAction.class)
    void persistsOneTrustedSuccessEvent(AuditAction action) {
        when(resolver.resolveCurrentAdmin()).thenReturn(context);
        when(em.getReference(User.class, 7L)).thenReturn(actor);
        String expectedType = switch (action) {
            case CATEGORY_CREATED, CATEGORY_RENAMED, CATEGORY_ACTIVATED, CATEGORY_DEACTIVATED -> "CATEGORY";
            case MEDICINE_CREATED, MEDICINE_METADATA_UPDATED, MEDICINE_PRICE_CHANGED,
                 MEDICINE_ACTIVATED, MEDICINE_DEACTIVATED, STOCK_INCREASED, STOCK_DECREASED -> "MEDICINE";
        };

        writer.recordSuccess(action, 42L);

        var captured = ArgumentCaptor.forClass(AuditEvent.class);
        verify(resolver).resolveCurrentAdmin();
        verify(em).getReference(User.class, context.actorId());
        verify(em).persist(captured.capture());
        verify(em, never()).merge(any());
        verify(em, never()).remove(any());
        verify(em, never()).flush();
        verifyNoMoreInteractions(resolver, em);
        verifyNoInteractions(actor);

        AuditEvent event = captured.getValue();
        assertSame(actor, event.actor());
        assertEquals(action.name(), event.action());
        assertEquals(expectedType, event.targetType());
        assertEquals(42L, event.targetId());
        assertEquals("SUCCESS", event.outcome());
        assertEquals(context.requestId().toString(), event.correlationId());
    }

    private void assertRejected(AuditAction action, Long targetId) {
        var error = assertThrows(ApiException.class, () -> writer.recordSuccess(action, targetId));
        assertEquals(INTERNAL_SERVER_ERROR, error.errorCode());
        assertEquals(INTERNAL_SERVER_ERROR.defaultMessage(), error.getMessage());
        verifyNoInteractions(resolver, em);
    }

    @Test
    void rejectsNullAction() {
        assertRejected(null, 42L);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(longs = {0, -1})
    void rejectsMissingOrNonpositiveTarget(Long id) {
        assertRejected(CATEGORY_CREATED, id);
    }

    @Test
    void rejectsReadOnlyFlagBeforeResolvingActor() {
        boolean previous = TransactionSynchronizationManager.isCurrentTransactionReadOnly();
        try {
            TransactionSynchronizationManager.setCurrentTransactionReadOnly(true);
            assertRejected(CATEGORY_CREATED, 42L);
        } finally {
            TransactionSynchronizationManager.setCurrentTransactionReadOnly(previous);
        }
    }

    @Test
    void declaresMandatoryTransactionPropagation() throws NoSuchMethodException {
        var method = AuditWriter.class.getMethod("recordSuccess", AuditAction.class, Long.class);
        var transaction = method.getAnnotation(Transactional.class);
        assertNotNull(transaction);
        assertEquals(Propagation.MANDATORY, transaction.propagation());
    }

    @ParameterizedTest
    @EnumSource(value = ApiErrorCode.class, names = {"UNAUTHORIZED", "FORBIDDEN", "INTERNAL_SERVER_ERROR"})
    void propagatesResolverFailure(ApiErrorCode code) {
        var failure = new ApiException(code);
        when(resolver.resolveCurrentAdmin()).thenThrow(failure);

        assertSame(failure, assertThrows(ApiException.class, () -> writer.recordSuccess(CATEGORY_CREATED, 42L)));
        verifyNoInteractions(em);
    }

    @Test
    void propagatesActorLookupFailureWithoutPersisting() {
        var failure = new EntityNotFoundException();
        when(resolver.resolveCurrentAdmin()).thenReturn(context);
        when(em.getReference(User.class, 7L)).thenThrow(failure);

        assertSame(failure, assertThrows(EntityNotFoundException.class,
            () -> writer.recordSuccess(CATEGORY_CREATED, 42L)));
        verify(em).getReference(User.class, 7L);
        verifyNoMoreInteractions(em);
    }

    @Test
    void propagatesPersistenceFailureWithoutRetrying() {
        var failure = new PersistenceException();
        when(resolver.resolveCurrentAdmin()).thenReturn(context);
        when(em.getReference(User.class, 7L)).thenReturn(actor);
        doThrow(failure).when(em).persist(any(AuditEvent.class));

        assertSame(failure, assertThrows(PersistenceException.class,
            () -> writer.recordSuccess(CATEGORY_CREATED, 42L)));
        verify(em).getReference(User.class, 7L);
        verify(em).persist(any(AuditEvent.class));
        verifyNoMoreInteractions(em);
    }

    @Test
    void resolvesFreshActorAndRequestForEachCall() {
        var next = new AuditContext(8L, UUID.randomUUID());
        User other = mock(User.class);
        when(resolver.resolveCurrentAdmin()).thenReturn(context, next);
        when(em.getReference(User.class, 7L)).thenReturn(actor);
        when(em.getReference(User.class, 8L)).thenReturn(other);

        writer.recordSuccess(CATEGORY_CREATED, 42L);
        writer.recordSuccess(CATEGORY_CREATED, 43L);

        var captured = ArgumentCaptor.forClass(AuditEvent.class);
        verify(resolver, times(2)).resolveCurrentAdmin();
        verify(em, times(2)).persist(captured.capture());
        var first = captured.getAllValues().get(0);
        var second = captured.getAllValues().get(1);
        assertNotSame(first, second);
        assertSame(actor, first.actor());
        assertSame(other, second.actor());
        assertEquals(context.requestId().toString(), first.correlationId());
        assertEquals(next.requestId().toString(), second.correlationId());
        assertEquals(42L, first.targetId());
        assertEquals(43L, second.targetId());
    }
}
