package com.medicare.catalog.application;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.medicare.catalog.api.AdminCategoryDtos.Response;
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
    private final AdminCategoryService service = new AdminCategoryService(categories);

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
