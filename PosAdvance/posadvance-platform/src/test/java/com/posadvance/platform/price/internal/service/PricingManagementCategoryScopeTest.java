package com.posadvance.platform.price.internal.service;

import com.posadvance.platform.category.api.CategoryQueryApi;
import com.posadvance.platform.common.exception.BusinessException;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Khóa hành vi lấy tên Category trong bảng giá theo phạm vi Merchant.
 *
 * <p>Chỉ Category thuộc Merchant hiện tại hoặc Category hệ thống dùng chung
 * mới được đọc tên qua public API của Category module; Category của tenant
 * khác bị bỏ qua để không lộ metadata xuyên tenant. Test dùng reflection vì
 * helper là chi tiết nội bộ của PricingManagementService; các dependency còn
 * lại không tham gia helper nên để null có chủ đích.
 */
class PricingManagementCategoryScopeTest {

    private static final String MERCHANT_ID = "merchant-1";
    private static final String OWN_CATEGORY_ID = "category-own";
    private static final String OTHER_TENANT_CATEGORY_ID = "category-other-tenant";

    @Test
    @SuppressWarnings("unchecked")
    void scopedCategoryNamesOmitsCategoryOutsideMerchantScope() throws Exception {
        CategoryQueryApi categoryQueryApi = mock(CategoryQueryApi.class);
        doThrow(new BusinessException("CATEGORY_ACCESS_DENIED", HttpStatus.FORBIDDEN))
                .when(categoryQueryApi)
                .validateCategoryAccess(OTHER_TENANT_CATEGORY_ID, MERCHANT_ID);
        when(categoryQueryApi.getCategoryNames(Set.of(OWN_CATEGORY_ID)))
                .thenReturn(Map.of(OWN_CATEGORY_ID, "Đồ uống"));

        PricingManagementService service = serviceWith(categoryQueryApi);
        Map<String, String> names = (Map<String, String>) scopedCategoryNamesMethod()
                .invoke(service, MERCHANT_ID, List.of(OWN_CATEGORY_ID, OTHER_TENANT_CATEGORY_ID));

        assertEquals(Map.of(OWN_CATEGORY_ID, "Đồ uống"), names);
        verify(categoryQueryApi).validateCategoryAccess(OWN_CATEGORY_ID, MERCHANT_ID);
        verify(categoryQueryApi).validateCategoryAccess(OTHER_TENANT_CATEGORY_ID, MERCHANT_ID);
    }

    @Test
    @SuppressWarnings("unchecked")
    void scopedCategoryNamesWithNoCategoryDoesNotCallCategoryModule() throws Exception {
        CategoryQueryApi categoryQueryApi = mock(CategoryQueryApi.class);
        PricingManagementService service = serviceWith(categoryQueryApi);

        Map<String, String> names = (Map<String, String>) scopedCategoryNamesMethod()
                .invoke(service, MERCHANT_ID, List.of());

        assertTrue(names.isEmpty());
        verifyNoInteractions(categoryQueryApi);
    }

    /** Tạo service chỉ với Category public API thật (mock), phần còn lại không dùng trong helper. */
    private PricingManagementService serviceWith(CategoryQueryApi categoryQueryApi) {
        return new PricingManagementService(
                null, null, categoryQueryApi, null, null, null, null, null, null);
    }

    /** Lấy helper nội bộ cần khóa hành vi phạm vi tenant. */
    private Method scopedCategoryNamesMethod() throws Exception {
        Method method = PricingManagementService.class.getDeclaredMethod(
                "scopedCategoryNames", String.class, Collection.class);
        method.setAccessible(true);
        return method;
    }
}
