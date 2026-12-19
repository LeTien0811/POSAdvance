package com.posadvance.platform.category.internal.web;

import com.posadvance.platform.category.api.CategoryQueryApi;
import com.posadvance.platform.category.api.SystemCategoryApi;
import com.posadvance.platform.category.api.CategoryWriteApi;
import com.posadvance.platform.category.api.MerchantCategoryAssignmentQueryApi;
import com.posadvance.platform.common.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * LOCAL-CAT-01 regression lock (test source only, NOT RUN in this task).
 * ManagePage.parseSort only allows joinedAt/effectiveFrom/effectiveTo, none of
 * which exist on the Category entity; the controller must apply its own
 * Category allowlist so the default sortOrder sort keeps working.
 */
class CategoryControllerSortTest {

    private final CategoryQueryApi queryApi = mock(CategoryQueryApi.class);
    private final CategoryController controller = new CategoryController(
            queryApi,
            mock(SystemCategoryApi.class),
            mock(CategoryWriteApi.class),
            mock(MerchantCategoryAssignmentQueryApi.class));

    private Pageable captureMerchantPageable(String sort, int page, int size) {
        when(queryApi.search(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(Page.empty());
        controller.search(null, null, null, null, page, size, sort, "MERCHANT", "merchant-1");
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        // Header WorkingContext của tab phải được chuyển nguyên xuống
        // service để cấp đang chọn (không phải cấp gốc) quyết định.
        verify(queryApi).search(isNull(), isNull(), isNull(), isNull(), captor.capture(),
                eq("MERCHANT"), eq("merchant-1"));
        return captor.getValue();
    }

    @Test
    void defaultSortOrderSortIsKeptWithTieBreaker() {
        Pageable pageable = captureMerchantPageable("sortOrder,asc", 0, 10);
        assertEquals(Sort.Direction.ASC, pageable.getSort().getOrderFor("sortOrder").getDirection());
        assertNotNull(pageable.getSort().getOrderFor("categoryId"));
        assertNull(pageable.getSort().getOrderFor("joinedAt"));
    }

    @Test
    void validFieldAndDirectionAreKept() {
        Pageable pageable = captureMerchantPageable("name,desc", 0, 10);
        assertEquals(Sort.Direction.DESC, pageable.getSort().getOrderFor("name").getDirection());
    }

    @Test
    void arbitrarySortFieldIsRejectedWithBadField() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.search(null, null, null, null, 0, 10, "joinedAt,asc", null, null));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("BAD_FIELD", ex.getMessage());
    }

    @Test
    void invalidDirectionIsRejectedWithBadField() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.searchSystemCategory(null, null, 0, 10, "name,sideways"));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
    }

    @Test
    void pageSizeIsClampedToOneToOneHundred() {
        assertEquals(100, captureMerchantPageable("sortOrder,asc", 0, 500).getPageSize());
        reset(queryApi);
        assertEquals(1, captureMerchantPageable("sortOrder,asc", -3, 0).getPageSize());
    }
}
