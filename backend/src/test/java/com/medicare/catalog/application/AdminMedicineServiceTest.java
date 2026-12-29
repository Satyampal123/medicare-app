package com.medicare.catalog.application;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.medicare.catalog.api.AdminMedicineDtos.Response;
import com.medicare.catalog.domain.Category;
import com.medicare.catalog.domain.Medicine;
import com.medicare.catalog.persistence.MedicineRepository;
import com.medicare.common.api.PageResponse;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import com.medicare.catalog.api.AdminMedicineDtos.Create;
import com.medicare.catalog.api.AdminMedicineDtos.Update;
import com.medicare.catalog.persistence.CategoryRepository;
import com.medicare.audit.application.AuditWriter;
import com.medicare.audit.domain.AuditAction;
import com.medicare.common.error.ApiException;
import com.medicare.common.error.ApiErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.transaction.annotation.Transactional;

class AdminMedicineServiceTest {
    private final MedicineRepository repository = mock(MedicineRepository.class);
    private final CategoryRepository categories = mock(CategoryRepository.class);
    private final AuditWriter audit = mock(AuditWriter.class);
    private final AdminMedicineService service = new AdminMedicineService(repository, categories, audit);
    private final Create input = new Create(7, "ABC", "Sample", "Maker", "Box", "Full", "25.5", false);

    @Test
    void locksThenFlushesBeforeRecordingCreation() {
        var category = spy(new Category("Care"));
        doReturn(7L).when(category).id();
        when(categories.findByIdForUpdate(7L)).thenReturn(Optional.of(category));
        when(repository.saveAndFlush(any(Medicine.class))).thenAnswer(call -> {
            Medicine entity = call.getArgument(0);
            assertSame(category, entity.category());
            assertNull(entity.imageKey());
            var saved = spy(entity);
            doReturn(42L).when(saved).id();
            return saved;
        });
        assertEquals(new Response(42, 7, "Care", "ABC", "Sample", "Maker", "Box", "Full", null,
                "25.50", 0, false, true, 0), service.create(input));
        var order = inOrder(categories, repository, audit);
        order.verify(categories).findByIdForUpdate(7L);
        order.verify(repository).saveAndFlush(any(Medicine.class));
        order.verify(audit).recordSuccess(AuditAction.MEDICINE_CREATED, 42L);
        verifyNoMoreInteractions(categories, repository, audit);
    }

    @Test
    void missingAndInactiveCategoriesPreventWrites() {
        assertEquals(ApiErrorCode.RESOURCE_NOT_FOUND, assertThrows(ApiException.class, () -> service.create(input)).errorCode());
        var category = new Category("Inactive");
        category.deactivate();
        when(categories.findByIdForUpdate(7L)).thenReturn(Optional.of(category));
        assertEquals(ApiErrorCode.RESOURCE_CONFLICT, assertThrows(ApiException.class, () -> service.create(input)).errorCode());
        verifyNoInteractions(repository, audit);
    }

    @Test
    void propagatesAuditFailure() {
        var category = new Category("Care");
        when(categories.findByIdForUpdate(7L)).thenReturn(Optional.of(category));
        var saved = medicine(category, 9, "ABC");
        when(repository.saveAndFlush(any(Medicine.class))).thenReturn(saved);
        var failure = new IllegalStateException();
        doThrow(failure).when(audit).recordSuccess(AuditAction.MEDICINE_CREATED, 9L);
        assertSame(failure, assertThrows(IllegalStateException.class, () -> service.create(input)));
    }

    @Test
    void failedFlushDoesNotAudit() {
        when(categories.findByIdForUpdate(7L)).thenReturn(Optional.of(new Category("Care")));
        when(repository.saveAndFlush(any(Medicine.class))).thenThrow(new IllegalStateException());
        assertThrows(IllegalStateException.class, () -> service.create(input));
        verifyNoInteractions(audit);
    }

    @Test
    void mapsBothStatesAndOrdersByNameThenId() {
        var category = spy(new Category("Care"));
        doReturn(8L).when(category).id();
        var a = medicine(category, 11, "ABC");
        var b = medicine(category, 15, "DEF");
        b.deactivate();
        var request = PageRequest.of(0, 20, Sort.by("name", "id"));
        when(repository.findAll(org.mockito.ArgumentMatchers.<Specification<Medicine>>notNull(), eq(request)))
                .thenReturn(new PageImpl<>(List.of(a, b), request, 2));
        assertEquals(new PageResponse<>(List.of(
                new Response(11, 8, "Care", "ABC", "Sample", "Maker", "Box", "Full", null, "10.00", 4, true, true, 3),
                new Response(15, 8, "Care", "DEF", "Sample", "Maker", "Box", "Full", null, "10.00", 4, true, false, 3)),
                0, 20, 2, 1), service.list(0, 20, null, null, null, null));
        verify(a, never()).imageKey();
        verify(b, never()).imageKey();
    }

    private Medicine medicine(Category category, long id, String sku) {
        var item = spy(new Medicine(category, sku, "Sample", "Maker", "Box", "Full", "internal", BigDecimal.TEN, true));
        doReturn(id).when(item).id();
        doReturn(4).when(item).stock();
        doReturn(3L).when(item).version();
        return item;
    }

    @Test
    void readOnlyEmptyPageRetainsTotals() throws Exception {
        assertTrue(AdminMedicineService.class.getMethod("list", int.class, int.class, String.class,
                Long.class, Boolean.class, Boolean.class).getAnnotation(Transactional.class).readOnly());
        var request = PageRequest.of(4, 2, Sort.by("name", "id"));
        when(repository.findAll(org.mockito.ArgumentMatchers.<Specification<Medicine>>notNull(), eq(request)))
                .thenReturn(new PageImpl<>(List.of(), request, 3));
        assertEquals(new PageResponse<>(List.of(), 4, 2, 3, 2), service.list(4, 2, "test", 2L, true, false));
    }

    private Medicine existing() {
        var category = spy(new Category("Care"));
        doReturn(7L).when(category).id();
        var item = spy(new Medicine(category, " SKU ", " Name ", " Maker ", " Box ", " Desc ",
                " key ", new BigDecimal("25"), true));
        doReturn(9L).when(item).id();
        when(repository.findByIdForUpdate(9L)).thenReturn(Optional.of(item));
        when(categories.findByIdForUpdate(7L)).thenReturn(Optional.of(category));
        return item;
    }

    @Test
    void validatesEverySuppliedFieldBeforeMutation() {
        var item = existing();
        for (boolean price : List.of(true, false)) {
            assertThrows(IllegalArgumentException.class, () -> item.patchDetails(new Category("Other"),
                    "Changed", "Other", "Pack", price ? "Valid" : "€".repeat(21846),
                    price ? new BigDecimal("1.001") : BigDecimal.ONE, false));
            assertEquals(new Response(9, 7, "Care", "SKU", "Name", "Maker", "Box", "Desc",
                    null, "25.00", 0, true, true, 0), service.update(9,
                    new Update(0, null, null, null, null, null, "25", null, null)));
            assertEquals("key", item.imageKey());
            assertNull(item.createdAt());
            assertNull(item.updatedAt());
        }
        verify(repository, never()).flush();
        verifyNoInteractions(audit);
        item.updateDetails(item.category(), " Full ", " Maker ", " Box ", " Desc ", " other ", BigDecimal.ONE, false);
        assertEquals("Full", item.name());
        assertEquals("other", item.imageKey());
        assertEquals(new BigDecimal("1.00"), item.price());
    }

    @Test
    void locksTargetThenFlushesAndAuditsInOrder() {
        var item = existing();
        var target = spy(new Category("Other"));
        doReturn(8L).when(target).id();
        when(categories.findByIdForUpdate(8L)).thenReturn(Optional.of(target));
        service.update(9, new Update(
                0, 8L, "Changed", null, null, null, "25.5", false, false));
        var order = inOrder(repository, categories, item, audit);
        order.verify(repository).findByIdForUpdate(9L);
        order.verify(categories).findByIdForUpdate(8L);
        order.verify(item).patchDetails(target, "Changed", null, null, null, new BigDecimal("25.5"), false);
        order.verify(item).deactivate();
        order.verify(repository).flush();
        order.verify(audit).recordSuccess(AuditAction.MEDICINE_METADATA_UPDATED, 9L);
        order.verify(audit).recordSuccess(AuditAction.MEDICINE_PRICE_CHANGED, 9L);
        order.verify(audit).recordSuccess(AuditAction.MEDICINE_DEACTIVATED, 9L);
        verify(categories, never()).findByIdForUpdate(7L);
    }

    @Test
    void versionPrecedesCategoryAndActivityOnlySkipsDetails() {
        var item = existing();
        assertEquals(ApiErrorCode.VERSION_CONFLICT, assertThrows(ApiException.class, () -> service.update(9,
                new Update(1, 8L, null, null, null, null, null, null, true))).errorCode());
        service.update(9, new Update(
                0, null, null, null, null, null, null, null, false));
        verify(item).deactivate();
        verify(item, never()).patchDetails(any(), any(), any(), any(), any(), any(), any());
        verifyNoInteractions(categories);
        verify(audit).recordSuccess(AuditAction.MEDICINE_DEACTIVATED, 9L);
    }

    @Test
    void missingAndInactiveTargetsCannotMutate() {
        var patch = new Update(
                0, 8L, "Changed", null, null, null, null, null, false);
        assertEquals(ApiErrorCode.RESOURCE_NOT_FOUND, assertThrows(ApiException.class, () -> service.update(9, patch)).errorCode());
        var item = existing();
        assertEquals(ApiErrorCode.RESOURCE_NOT_FOUND, assertThrows(ApiException.class, () -> service.update(9, patch)).errorCode());
        var inactive = new Category("Inactive");
        inactive.deactivate();
        when(categories.findByIdForUpdate(8L)).thenReturn(Optional.of(inactive));
        assertEquals(ApiErrorCode.RESOURCE_CONFLICT, assertThrows(ApiException.class, () -> service.update(9, patch)).errorCode());
        assertTrue(item.active());
        assertEquals("Name", item.name());
        verifyNoInteractions(audit);
        verify(repository, never()).flush();
    }

    @Test
    void inactiveSameCategorySkipsLockUntilReactivation() {
        var item = existing();
        item.deactivate();
        service.update(9, new Update(
                0, 7L, "Changed", null, null, null, null, null, null));
        verifyNoInteractions(categories);
        verify(audit).recordSuccess(AuditAction.MEDICINE_METADATA_UPDATED, 9L);
        service.update(9, new Update(
                0, null, null, null, null, null, null, null, true));
        verify(categories).findByIdForUpdate(7L);
        verify(audit).recordSuccess(AuditAction.MEDICINE_ACTIVATED, 9L);
        assertTrue(item.active());
        assertEquals(0, item.stock());
    }

    @Test
    void flushFailurePreventsAudits() {
        existing();
        doThrow(new IllegalStateException()).when(repository).flush();
        assertThrows(IllegalStateException.class, () -> service.update(9,
                new Update(0, null, null, null, null, null, "30", null, null)));
        verifyNoInteractions(audit);
    }

    @Test
    void auditFailureEscapesTransaction() {
        existing();
        doThrow(new IllegalStateException()).when(audit).recordSuccess(AuditAction.MEDICINE_PRICE_CHANGED, 9L);
        assertThrows(IllegalStateException.class, () -> service.update(9,
                new Update(0, null, null, null, null, null, "30", null, null)));
        verify(repository).flush();
    }
}
