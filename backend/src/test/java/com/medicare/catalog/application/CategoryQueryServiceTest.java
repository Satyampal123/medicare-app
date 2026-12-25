package com.medicare.catalog.application;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.medicare.catalog.api.CategoryDtos.Summary;
import com.medicare.catalog.domain.Category;
import com.medicare.catalog.persistence.CategoryRepository;
import com.medicare.common.api.PageResponse;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

class CategoryQueryServiceTest {
    private final CategoryRepository categories = mock(CategoryRepository.class);
    private final CategoryQueryService service = new CategoryQueryService(categories);

    @Test
    void mapsOnlyPublicFieldsAndPreservesTotalsOnLastPage() {
        var request = PageRequest.of(2, 2, Sort.by("name", "id"));
        var category = mock(Category.class);
        when(category.id()).thenReturn(17L);
        when(category.name()).thenReturn("Vitamins");
        when(categories.findByActiveTrue(request)).thenReturn(new PageImpl<>(List.of(category), request, 5));

        assertEquals(new PageResponse<>(List.of(new Summary(17, "Vitamins")), 2, 2, 5, 3),
                service.list(2, 2));
        verify(categories).findByActiveTrue(request);
        verifyNoMoreInteractions(categories);
    }

    @Test
    void returnsEmptyPageWhenNoActiveCategoriesExist() {
        var request = PageRequest.of(0, 20, Sort.by("name", "id"));
        when(categories.findByActiveTrue(request)).thenReturn(Page.empty(request));
        assertEquals(new PageResponse<>(List.of(), 0, 20, 0, 0), service.list(0, 20));
    }
}
