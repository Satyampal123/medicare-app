package com.medicare.catalog.application;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.medicare.audit.application.AuditWriter;
import com.medicare.audit.domain.AuditAction;
import com.medicare.catalog.api.AdminCategoryDtos.Response;
import com.medicare.catalog.api.AdminCategoryDtos.Update;
import com.medicare.catalog.persistence.MedicineRepository;
import com.medicare.common.error.ApiErrorCode;
import java.util.Optional;
import com.medicare.common.error.ApiException;
import com.medicare.catalog.domain.Category;
import com.medicare.catalog.persistence.CategoryRepository;
import com.medicare.common.api.PageResponse;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

class AdminCategoryServiceTest {
    private final CategoryRepository categories = mock(CategoryRepository.class);
    private final AuditWriter audit = mock(AuditWriter.class);
    private final MedicineRepository medicines = mock(MedicineRepository.class);
    private final AdminCategoryService service = new AdminCategoryService(categories, audit, medicines);

    private Category existing(String name) {
        var category = spy(new Category(name));
        doReturn(2L).when(category).id();
        return category;
    }

    @Test
    void locksBeforeCheckingReferencesAndFlushesBeforeBothEvents() {
        var category = existing("A");
        when(categories.findByIdForUpdate(2L)).thenReturn(Optional.of(category));
        service.update(2, new Update(category.version(), "  Care &  Aid ", false));
        assertEquals("Care &  Aid", category.name());
        assertFalse(category.active());
        var order = inOrder(categories, medicines, audit);
        order.verify(categories).findByIdForUpdate(2L);
        order.verify(medicines).existsByCategoryIdAndActiveTrue(2L);
        order.verify(categories).flush();
        order.verify(audit).recordSuccess(AuditAction.CATEGORY_RENAMED, 2L);
        order.verify(audit).recordSuccess(AuditAction.CATEGORY_DEACTIVATED, 2L);
        verifyNoMoreInteractions(categories, medicines, audit);
    }

    @Test
    void blocksActiveReferencesBeforeFlush() {
        when(categories.findByIdForUpdate(2L)).thenReturn(Optional.of(new Category("Care")));
        when(medicines.existsByCategoryIdAndActiveTrue(2L)).thenReturn(true);
        assertEquals(ApiErrorCode.RESOURCE_CONFLICT, assertThrows(ApiException.class,
                () -> service.update(2, new Update(0, null, false))).errorCode());
        verify(categories, never()).flush();
        verifyNoInteractions(audit);
    }

    @Test
    void ordinaryUpdatesUseOptimisticReadAndSkipUnchangedFields() {
        var category = existing("Care");
        category.deactivate();
        when(categories.findById(2L)).thenReturn(Optional.of(category));
        service.update(2, new Update(0, " Care ", true));
        assertTrue(category.active());
        verify(categories).findById(2L);
        verify(categories).flush();
        verify(audit).recordSuccess(AuditAction.CATEGORY_ACTIVATED, 2L);
        verifyNoMoreInteractions(categories, audit, medicines);
    }

    @Test
    void staleBeforeNoOpAndNoWritesOnInvalidRequests() {
        var category = existing("Care");
        when(categories.findById(2L)).thenReturn(Optional.of(category));
        assertEquals(ApiErrorCode.RESOURCE_NOT_FOUND, assertThrows(ApiException.class,
                () -> service.update(3, new Update(0, "Care", null))).errorCode());
        assertEquals(ApiErrorCode.VERSION_CONFLICT, assertThrows(ApiException.class,
                () -> service.update(2, new Update(1, "Care", null))).errorCode());
        for (String name : List.of("", "   ", "💊".repeat(101))) {
            assertEquals(ApiErrorCode.INVALID_INPUT, assertThrows(ApiException.class,
                    () -> service.update(2, new Update(0, name, null))).errorCode());
        }
        service.update(2, new Update(0, " Care ", true));
        verify(categories, never()).flush();
        verifyNoInteractions(medicines, audit);
    }

    @Test
    void propagatesFlushAndAuditFailures() {
        when(categories.findById(2L)).thenReturn(Optional.of(new Category("Care")));
        var conflict = new org.springframework.dao.OptimisticLockingFailureException("race");
        doThrow(conflict).doNothing().when(categories).flush();
        assertSame(conflict, assertThrows(RuntimeException.class,
                () -> service.update(2, new Update(0, "CARE", null))));
        verifyNoInteractions(audit);
        var failure = new IllegalStateException();
        doThrow(failure).when(audit).recordSuccess(AuditAction.CATEGORY_RENAMED, 2L);
        assertSame(failure, assertThrows(RuntimeException.class,
                () -> service.update(2, new Update(0, "💊".repeat(100), null))));
    }

    @Test
    void flushesNormalizedCategoryBeforeAuditingGeneratedId() {
        String name = "Care &  Aid" + "💊".repeat(89);
        var saved = mock(Category.class);
        when(saved.id()).thenReturn(42L);
        when(saved.name()).thenReturn(name);
        when(saved.active()).thenReturn(true);
        when(categories.saveAndFlush(any(Category.class))).thenReturn(saved);
        assertEquals(new Response(42, name, true, 0), service.create("\u2003" + name + "  "));
        var order = inOrder(categories, audit);
        order.verify(categories).saveAndFlush(argThat(c -> c.name().equals(name) && c.active() && c.version() == 0));
        order.verify(audit).recordSuccess(AuditAction.CATEGORY_CREATED, 42L);
        verifyNoMoreInteractions(categories, audit);
    }

    @Test
    void rejectsInvalidDomainNamesBeforeWriting() {
        for (String name : new String[]{null, "  ", "💊".repeat(101)}) {
            var error = assertThrows(ApiException.class, () -> service.create(name));
            assertEquals("Invalid value", error.fieldErrors().get("name"));
        }
        verifyNoInteractions(categories, audit);
    }

    @Test
    void propagatesPersistenceFailureWithoutAuditing() {
        var failure = new org.springframework.dao.DataIntegrityViolationException("duplicate");
        when(categories.saveAndFlush(any(Category.class))).thenThrow(failure);
        assertSame(failure, assertThrows(RuntimeException.class, () -> service.create("Care")));
        verifyNoInteractions(audit);
    }

    @Test
    void propagatesAuditFailure() {
        var saved = mock(Category.class);
        when(saved.id()).thenReturn(17L);
        when(categories.saveAndFlush(any(Category.class))).thenReturn(saved);
        var failure = new IllegalStateException();
        doThrow(failure).when(audit).recordSuccess(AuditAction.CATEGORY_CREATED, 17L);
        assertSame(failure, assertThrows(IllegalStateException.class, () -> service.create("Care")));
    }

    @Test
    void mapsAdminFieldsAndPreservesTotalsOnLastPage() {
        var request = PageRequest.of(2, 2, Sort.by("name", "id"));
        var category = mock(Category.class);
        when(category.id()).thenReturn(17L);
        when(category.name()).thenReturn("Vitamins");
        when(category.version()).thenReturn(7L);
        when(categories.findAll(request)).thenReturn(new PageImpl<>(List.of(category), request, 5));

        assertEquals(new PageResponse<>(List.of(new Response(17, "Vitamins", false, 7)), 2, 2, 5, 3),
                service.list(2, 2, null));
        verify(categories).findAll(request);
        verifyNoMoreInteractions(categories);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void filtersByRequestedActivity(boolean active) {
        var request = PageRequest.of(0, 20, Sort.by("name", "id"));
        when(categories.findByActive(active, request)).thenReturn(Page.empty(request));
        assertEquals(new PageResponse<>(List.of(), 0, 20, 0, 0), service.list(0, 20, active));
    }
}
