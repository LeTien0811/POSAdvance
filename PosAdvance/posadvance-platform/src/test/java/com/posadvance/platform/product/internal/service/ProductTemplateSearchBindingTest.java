package com.posadvance.platform.product.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.posadvance.platform.category.api.ProductCategoryAssignmentQueryApi;
import com.posadvance.platform.category.api.dto.ProductCategoryDto;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/**
 * Dot 3B Commit 5: duong doc tuong thich /api/v1/product-templates
 * doc mot bang products (initial_product = true, ACTIVE), khong doc
 * bang product_templates cu; loc Category qua API module Category
 * truoc phan trang; keyword/activity chuan hoa, page/size kep.
 * Muse-side NOT_RUN.
 */
class ProductTemplateSearchBindingTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final ProductCategoryAssignmentQueryApi categoryAssignments =
            mock(ProductCategoryAssignmentQueryApi.class);
    private final ProductTemplateService service =
            new ProductTemplateService(jdbc, categoryAssignments);
    private final AtomicReference<String> sql = new AtomicReference<>();
    private final AtomicReference<Object[]> params = new AtomicReference<>();

    @SuppressWarnings("unchecked")
    private void stubEmptyQuery() {
        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class)))
                .thenAnswer(invocation -> {
                    sql.set(invocation.getArgument(0));
                    // JdbcTemplate.query la varargs: Mockito phang cac tham so
                    // SQL thanh tung argument rieng (argument 2 la tham so dau
                    // tien, khong phai Object[]), nen gom tu argument 2 tro di.
                    params.set(Arrays.copyOfRange(invocation.getArguments(), 2,
                            invocation.getArguments().length));
                    return List.of();
                });
    }

    @Test
    void omittedFiltersReadOneTableWithoutCategoryLookup() {
        stubEmptyQuery();
        assertEquals(List.of(), service.listPublished(null, null, null, 0, 20));
        assertTrue(sql.get().contains("initial_product = true"));
        assertTrue(sql.get().contains("status = 'ACTIVE'"));
        assertTrue(!sql.get().contains("product_templates"));
        assertEquals(List.of(20, 0), List.of(params.get()));
        verify(categoryAssignments, never()).getByCategoryId(anyString());
    }

    @Test
    void blankFiltersAndPaginationAreNormalized() {
        stubEmptyQuery();
        assertEquals(List.of(), service.listPublished(" ", "  ", "", -1, 1000));
        assertEquals(List.of(100, 0), List.of(params.get()));
    }

    @Test
    void suppliedFiltersAreRetainedAndActivityNormalized() {
        stubEmptyQuery();
        when(categoryAssignments.getByCategoryId("cat-1")).thenReturn(List.of(
                new ProductCategoryDto("pc-1", "cat-1", "tpl-1",
                        null, null, null, null)));
        assertEquals(List.of(),
                service.listPublished(" Sua ", " cat-1 ", " retail_grocery ", 1, 10));
        assertTrue(sql.get().contains("locate(?, lower(p.name))"));
        assertEquals(List.of("RETAIL_GROCERY", "sua", "sua", "tpl-1", 10, 10),
                List.of(params.get()));
    }

    @Test
    void categoryWithoutAssignmentsReturnsEmptyWithoutSql() {
        when(categoryAssignments.getByCategoryId("cat-empty"))
                .thenReturn(List.of());
        assertEquals(List.of(),
                service.listPublished(null, "cat-empty", null, 0, 20));
        verify(jdbc, never()).query(anyString(), any(RowMapper.class),
                any(Object[].class));
    }
}
