package com.medicare.catalog.application;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.medicare.catalog.api.MedicineDtos.Summary;
import com.medicare.catalog.domain.Category;
import com.medicare.catalog.domain.Medicine;
import com.medicare.catalog.persistence.MedicineRepository;
import com.medicare.common.api.PageResponse;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.junit.jupiter.api.Test;

class MedicineQueryServiceTest {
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
                new MedicineQueryService(repository).list(1, 2));
        verify(medicine, never()).imageKey();
    }
    @Test
    void acceptsSearchAndCategoryFilters() {

        var repository = mock(MedicineRepository.class);

        var request = PageRequest.of(
                0,
                20,
                Sort.by("name", "id")
        );

        when(repository.findAll(
                org.mockito.ArgumentMatchers.<Specification<Medicine>>notNull(),
                eq(request)
        )).thenReturn(
                new PageImpl<>(
                        List.of(),
                        request,
                        0
                )
        );

        var service = new MedicineQueryService(repository);

        var response = service.list(
                0,
                20,
                "dolo",
                2L
        );

        assertEquals(
                new PageResponse<>(
                        List.of(),
                        0,
                        20,
                        0,
                        0
                ),
                response
        );

        verify(repository).findAll(
                org.mockito.ArgumentMatchers.<Specification<Medicine>>notNull(),
                eq(request)
        );
    }
}
