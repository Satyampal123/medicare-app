package com.medicare.inventory.application;

import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.PersistenceUnitUtil;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import com.medicare.inventory.api.AdminInventoryDtos.Movement;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.medicare.audit.application.AuditContextResolver;
import com.medicare.audit.application.AuditWriter;
import com.medicare.audit.domain.AuditAction;
import com.medicare.auth.domain.User;
import com.medicare.catalog.domain.Category;
import com.medicare.catalog.domain.Medicine;
import com.medicare.catalog.persistence.MedicineRepository;
import com.medicare.common.error.ApiErrorCode;
import com.medicare.common.error.ApiException;
import com.medicare.inventory.api.AdminInventoryDtos.Adjustment;
import com.medicare.inventory.domain.InventoryMovement;
import com.medicare.inventory.persistence.InventoryMovementRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

class AdminInventoryServiceTest {
    private final MedicineRepository medicines = mock(MedicineRepository.class);
    private final InventoryMovementRepository movements = mock(InventoryMovementRepository.class);
    private final AuditContextResolver resolver = mock(AuditContextResolver.class);
    private final EntityManager entities = mock(EntityManager.class);
    private final AuditWriter audit = mock(AuditWriter.class);
    private final AdminInventoryService service = new AdminInventoryService(medicines, movements, resolver, entities, audit);
    private final User actor = mock(User.class);

    private Medicine fixture() {
        var category = new Category("Care");
        var item = spy(new Medicine(category, "SKU", "Name", "Lab", "Box", "Desc", null, BigDecimal.ONE, false));
        item.adjustStock(10);
        when(medicines.findByIdForUpdate(5L)).thenReturn(Optional.of(item));
        return item;
    }

    private void reject(long version, int delta, ApiErrorCode code) {
        assertEquals(code, assertThrows(ApiException.class, () ->
                service.adjust(5, new Adjustment(version, delta, "Count"))).errorCode());
        verify(medicines, never()).flush();
        verifyNoInteractions(resolver, movements, audit, entities);
    }

    @Test
    void missingMedicine() {
        reject(0, 1, ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void versionPrecedesStockAndExhaustionPreventsMutation() {
        var item = fixture();
        reject(1, -11, ApiErrorCode.VERSION_CONFLICT);
        reject(0, -11, ApiErrorCode.RESOURCE_CONFLICT);
        reject(0, Integer.MIN_VALUE, ApiErrorCode.RESOURCE_CONFLICT);
        reject(0, Integer.MAX_VALUE, ApiErrorCode.RESOURCE_CONFLICT);
        doReturn(Long.MAX_VALUE).when(item).version();
        reject(Long.MAX_VALUE, 1, ApiErrorCode.RESOURCE_CONFLICT);
        assertEquals(10, item.stock());
    }

    private void configureWrites() {
        when(resolver.resolveCurrentAdmin()).thenReturn(new AuditContextResolver.AuditContext(7, UUID.randomUUID()));
        when(entities.getReference(User.class, 7L)).thenReturn(actor);
        @SuppressWarnings("unchecked")
        TypedQuery<Instant> timestamp = mock(TypedQuery.class);
        when(entities.createQuery(anyString(), eq(Instant.class))).thenReturn(timestamp);
        when(timestamp.setParameter("id", 19L)).thenReturn(timestamp);
        when(timestamp.getSingleResult()).thenReturn(Instant.EPOCH);
        when(movements.saveAndFlush(any(InventoryMovement.class))).thenAnswer(call -> {
            InventoryMovement saved = spy((InventoryMovement) call.getArgument(0));
            doReturn(19L).when(saved).id();
            return saved;
        });
    }

    @ParameterizedTest
    @ValueSource(ints = {15, -10})
    void locksAndPersistsInOrder(int delta) {
        var item = fixture();
        if (delta < 0) {
            item.deactivate();
            item.category().deactivate();
        }
        clearInvocations(item);
        configureWrites();
        var result = service.adjust(5, new Adjustment(0, delta, "Count"));
        var sequence = inOrder(medicines, resolver, entities, item, movements, audit);
        sequence.verify(medicines).findByIdForUpdate(5L);
        sequence.verify(resolver).resolveCurrentAdmin();
        sequence.verify(entities).getReference(User.class, 7L);
        sequence.verify(item).adjustStock(delta);
        sequence.verify(medicines).flush();
        var captor = ArgumentCaptor.forClass(InventoryMovement.class);
        sequence.verify(movements).saveAndFlush(captor.capture());
        sequence.verify(audit).recordSuccess(delta > 0 ? AuditAction.STOCK_INCREASED : AuditAction.STOCK_DECREASED, 5L);
        assertSame(actor, captor.getValue().actor());
        assertSame(item, captor.getValue().medicine());
        assertEquals(10 + delta, result.stock());
        assertEquals(result.stock(), result.movement().balance());
        assertEquals(19, result.movement().id());
        assertEquals(Instant.EPOCH, result.movement().createdAt());
        assertEquals(7, result.movement().actorId());
        verify(item, never()).category();
    }

    @ParameterizedTest
    @ValueSource(strings = {"medicine", "movement", "audit"})
    void propagatesWithoutRetry(String stage) {
        fixture();
        configureWrites();
        var failure = new IllegalStateException();
        switch (stage) {
            case "medicine" -> doThrow(failure).when(medicines).flush();
            case "movement" -> doThrow(failure).when(movements).saveAndFlush(any(InventoryMovement.class));
            case "audit" -> doThrow(failure).when(audit).recordSuccess(AuditAction.STOCK_INCREASED, 5L);
        }
        assertSame(failure, assertThrows(IllegalStateException.class, () ->
                service.adjust(5, new Adjustment(0, 3, "Count"))));
        verify(medicines).findByIdForUpdate(5L);
        verify(medicines).flush();
        if (stage.equals("medicine")) verifyNoInteractions(movements);
        if (!stage.equals("audit")) verifyNoInteractions(audit);
    }

    @Test
    void historyRequiresExistingMedicine() {
        assertEquals(ApiErrorCode.RESOURCE_NOT_FOUND,
                assertThrows(ApiException.class, () -> service.history(5, 0, 20)).errorCode());
        verify(medicines).existsById(5L);
        verifyNoMoreInteractions(medicines, movements, entities, resolver, audit);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void historyUsesOnlyExistenceAndOrderedPage(boolean empty) {
        var request = PageRequest.of(1, 2);
        var row = mock(InventoryMovement.class);
        var time = Instant.parse("2026-01-01T01:02:03.123456Z");
        when(row.id()).thenReturn(8L);
        when(row.actor()).thenReturn(actor);
        when(row.kind()).thenReturn("ADJUSTMENT");
        when(row.delta()).thenReturn(-5);
        when(row.balance()).thenReturn(0);
        when(row.reason()).thenReturn("Count  A");
        when(row.createdAt()).thenReturn(time);
        when(medicines.existsById(5L)).thenReturn(true);
        when(movements.findByMedicineIdOrderByCreatedAtDescIdDesc(5L, request))
                .thenReturn(new PageImpl<>(empty ? List.of() : List.of(row), request, empty ? 0 : 3));
        var factory = mock(EntityManagerFactory.class);
        var ids = mock(PersistenceUnitUtil.class);
        when(entities.getEntityManagerFactory()).thenReturn(factory);
        when(factory.getPersistenceUnitUtil()).thenReturn(ids);
        when(ids.getIdentifier(actor)).thenReturn(12L);
        var result = service.history(5, 1, 2);
        assertEquals(empty ? List.of() : List.of(new Movement(8, 5, "ADJUSTMENT", -5, 0, "Count  A", 12, time)),
                result.items());
        assertEquals(1, result.page());
        assertEquals(2, result.size());
        assertEquals(empty ? 0 : 3, result.totalElements());
        assertEquals(empty ? 0 : 2, result.totalPages());
        verify(medicines).existsById(5L);
        verify(movements).findByMedicineIdOrderByCreatedAtDescIdDesc(5L, request);
        verify(entities).getEntityManagerFactory();
        verify(row, never()).medicine();
        verifyNoMoreInteractions(medicines, movements, resolver, audit, entities, actor);
    }

    @Test
    void historyDoesNotRetryFailedReads() {
        when(medicines.existsById(5L)).thenReturn(true);
        var request = PageRequest.of(0, 20);
        when(movements.findByMedicineIdOrderByCreatedAtDescIdDesc(5L, request)).thenThrow(IllegalStateException.class);
        assertThrows(IllegalStateException.class, () -> service.history(5, 0, 20));
        verify(medicines).existsById(5L);
        verify(movements).findByMedicineIdOrderByCreatedAtDescIdDesc(5L, request);
        verifyNoMoreInteractions(medicines, movements, entities, resolver, audit);
    }
}
