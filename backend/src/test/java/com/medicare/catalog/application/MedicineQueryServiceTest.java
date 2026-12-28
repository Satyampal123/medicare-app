package com.medicare.catalog.application;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.medicare.catalog.api.MedicineDtos.Detail;
import com.medicare.catalog.api.MedicineDtos.Summary;
import com.medicare.catalog.domain.Category;
import com.medicare.catalog.domain.Medicine;
import com.medicare.catalog.persistence.MedicineRepository;
import com.medicare.common.api.PageResponse;
import com.medicare.common.error.ApiErrorCode;
import com.medicare.common.error.ApiException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

class MedicineQueryServiceTest {
    @Test
    void absentActiveMedicineIsNotFound() {
        var repository = mock(MedicineRepository.class);
        when(repository.findOne(org.mockito.ArgumentMatchers.<Specification<Medicine>>notNull()))
                .thenReturn(Optional.empty());
        var service = new MedicineQueryService(repository);
        var error = assertThrows(ApiException.class, () -> service.detail(42));
        assertEquals(ApiErrorCode.RESOURCE_NOT_FOUND, error.errorCode());
    }

    @ParameterizedTest
    @CsvSource({"0,false", "5,true"})
    void detailIncludesDescriptionAndAvailability(int stock, boolean available) {
        var repository = mock(MedicineRepository.class);
        var category = mock(Category.class);
        when(category.id()).thenReturn(7L);
        var medicine = spy(new Medicine(category, "SKU", "Sample", "Maker", "Box",
                "Full description", "private-key", BigDecimal.TEN, true));
        doReturn(42L).when(medicine).id();
        doReturn(stock).when(medicine).stock();
        when(repository.findOne(org.mockito.ArgumentMatchers.<Specification<Medicine>>notNull()))
                .thenReturn(Optional.of(medicine));
        assertEquals(new Detail(42, 7, "SKU", "Sample", "Maker", "Box", "Full description",
                null, "10.00", available, true), new MedicineQueryService(repository).detail(42));
        verify(medicine, never()).imageKey();
    }

    @ParameterizedTest
    @CsvSource({"0,false", "1,true", "25,true"})
    void mapsAvailabilityAndPublicFieldsInStableOrder(int stock, boolean available) {
        var repository = mock(MedicineRepository.class);
        var category = mock(Category.class);
        when(category.id()).thenReturn(9L);
        var medicine = mock(Medicine.class);
        when(medicine.id()).thenReturn(11L);
        when(medicine.category()).thenReturn(category);
        when(medicine.sku()).thenReturn("TEST-11");
        when(medicine.name()).thenReturn("Sample");
        when(medicine.manufacturer()).thenReturn("Maker");
        when(medicine.pack()).thenReturn("Box");
        when(medicine.price()).thenReturn(new BigDecimal("80.00"));
        when(medicine.stock()).thenReturn(stock);
        when(medicine.requiresPrescription()).thenReturn(true);

        var request = PageRequest.of(1, 2, Sort.by("name", "id"));
        when(repository.findAll(org.mockito.ArgumentMatchers.<Specification<Medicine>>notNull(), eq(request)))
                .thenReturn(new PageImpl<>(List.of(medicine), request, 3));
        var item = new Summary(11, 9, "TEST-11", "Sample", "Maker", "Box", null, "80.00", available, true);
        assertEquals(new PageResponse<>(List.of(item), 1, 2, 3, 2),
                new MedicineQueryService(repository).list(1, 2, null, null));
        verify(medicine, never()).imageKey();
    }
}
