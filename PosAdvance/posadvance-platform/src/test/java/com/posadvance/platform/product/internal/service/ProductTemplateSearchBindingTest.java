package com.posadvance.platform.product.internal.service;

import com.posadvance.platform.product.internal.repository.ProductTemplateRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import java.util.List;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class ProductTemplateSearchBindingTest {
    private final ProductTemplateRepository repository = mock(ProductTemplateRepository.class);
    private final ProductTemplateService service = new ProductTemplateService(repository, null, null);

    @Test
    void omittedFiltersUseTypedEmptyStringsInsteadOfJdbcNull() {
        when(repository.searchPublished("", "", "", PageRequest.of(0, 20))).thenReturn(List.of());
        assertEquals(List.of(), service.listPublished(null, null, null, 0, 20));
        verify(repository).searchPublished("", "", "", PageRequest.of(0, 20));
    }

    @Test
    void blankFiltersAndPaginationAreNormalized() {
        when(repository.searchPublished("", "", "", PageRequest.of(0, 100))).thenReturn(List.of());
        assertEquals(List.of(), service.listPublished(" ", "  ", "", -1, 1000));
        verify(repository).searchPublished("", "", "", PageRequest.of(0, 100));
    }

    @Test
    void suppliedFiltersAreRetainedAndActivityNormalized() {
        when(repository.searchPublished("sua", "cat-1", "RETAIL_GROCERY", PageRequest.of(1, 10)))
                .thenReturn(List.of());
        assertEquals(List.of(), service.listPublished(" sua ", " cat-1 ", " retail_grocery ", 1, 10));
        verify(repository).searchPublished("sua", "cat-1", "RETAIL_GROCERY", PageRequest.of(1, 10));
    }
}
