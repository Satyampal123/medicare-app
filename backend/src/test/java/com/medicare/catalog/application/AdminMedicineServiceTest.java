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
}
