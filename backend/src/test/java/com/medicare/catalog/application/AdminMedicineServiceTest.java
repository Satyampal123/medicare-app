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
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.transaction.annotation.Transactional;

class AdminMedicineServiceTest {
    private final MedicineRepository repository = mock(MedicineRepository.class);
    private final AdminMedicineService service = new AdminMedicineService(repository);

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
