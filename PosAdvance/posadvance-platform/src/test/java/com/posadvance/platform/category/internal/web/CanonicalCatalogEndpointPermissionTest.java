package com.posadvance.platform.category.internal.web;

import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.product.internal.web.ProductController;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CanonicalCatalogEndpointPermissionTest {
    private static Set<String> actions(Class<?> controller, String method) {
        Method target = Arrays.stream(controller.getDeclaredMethods())
                .filter(candidate -> candidate.getName().equals(method))
                .findFirst().orElseThrow();
        RequirePermission guard = target.getAnnotation(RequirePermission.class);
        assertNotNull(guard, method);
        return Set.copyOf(Arrays.asList(guard.action().split(",")));
    }

    @Test
    void canonicalReadGrantsCanReachReadEndpointsWithoutWriteAuthority() {
        assertTrue(actions(CategoryController.class, "search").contains("CATEGORY_READ"));
        assertTrue(actions(CategoryController.class, "detail").contains("CATEGORY_READ"));
        assertTrue(actions(CategoryController.class, "getMerchantAssignments").contains("CATEGORY_READ"));
        assertTrue(actions(ProductController.class, "list").contains("PRODUCT_READ"));
        assertTrue(actions(ProductController.class, "detail").contains("PRODUCT_READ"));
        assertTrue(actions(ProductController.class, "capabilities").contains("PRODUCT_READ"));
        assertFalse(actions(CategoryController.class, "create").contains("CATEGORY_READ"));
        assertFalse(actions(CategoryController.class, "update").contains("CATEGORY_READ"));
        assertFalse(actions(CategoryController.class, "inActive").contains("CATEGORY_READ"));
        assertFalse(actions(ProductController.class, "create").contains("PRODUCT_READ"));
        assertFalse(actions(ProductController.class, "update").contains("PRODUCT_READ"));
        assertFalse(actions(ProductController.class, "deactivate").contains("PRODUCT_READ"));
    }

    @Test
    void createGrantDoesNotBecomeStatusChangeOrAdoptionAuthority() {
        assertTrue(actions(CategoryController.class, "create").contains("CATEGORY_CREATE"));
        assertTrue(actions(ProductController.class, "create").contains("PRODUCT_CREATE"));
        assertFalse(actions(CategoryController.class, "inActive").contains("CATEGORY_CREATE"));
        // Commit 4/7 (2c): use-initial + POST/PUT merchant-assignments
        // đã gỡ; copy-customize/status theo CATEGORY_MANAGE song song legacy.
        assertTrue(actions(CategoryController.class, "copyCustomize").contains("CATEGORY_MANAGE"));
        assertFalse(actions(CategoryController.class, "copyCustomize").contains("CATEGORY_READ"));
        assertTrue(actions(CategoryController.class, "changeStatus").contains("CATEGORY_MANAGE"));
        assertFalse(actions(CategoryController.class, "changeStatus").contains("CATEGORY_READ"));
        assertTrue(java.util.Arrays.stream(CategoryController.class.getDeclaredMethods())
                .noneMatch(m -> m.getName().equals("useInitialCategory")
                        || m.getName().equals("createMerchantAssignment")
                        || m.getName().equals("updateMerchantAssignment")));
        assertFalse(actions(ProductController.class, "deactivate").contains("PRODUCT_CREATE"));
        assertFalse(actions(ProductController.class, "adoptTemplate").contains("PRODUCT_CREATE"));
        assertTrue(actions(CategoryController.class, "update").contains("CATEGORY_MANAGEMENT"));
        // Commit 1 Category đợt 1: CATEGORY_MANAGE chuẩn song song legacy ở
        // mọi đường ghi, không biến READ thành quyền ghi.
        assertTrue(actions(CategoryController.class, "create").contains("CATEGORY_MANAGE"));
        assertTrue(actions(CategoryController.class, "update").contains("CATEGORY_MANAGE"));
        assertTrue(actions(CategoryController.class, "inActive").contains("CATEGORY_MANAGE"));
        assertTrue(actions(CategoryController.class, "active").contains("CATEGORY_MANAGE"));
        assertTrue(actions(CategoryController.class, "replaceAndInactivate").contains("CATEGORY_MANAGE"));
        assertFalse(actions(CategoryController.class, "create").contains("CATEGORY_READ"));
        assertTrue(actions(ProductController.class, "update").contains("PRODUCT_MANAGEMENT"));
    }

    @Test
    void systemCategoryEndpointsRequireSystemPermissions() {
        // Commit 3/7 (2b): /categories/system* bắt buộc
        // SYSTEM_CATEGORY_READ/MANAGE song song SYSTEM_CATEGORY_MANAGEMENT;
        // READ không thành quyền ghi, quyền Merchant không qua đường System.
        assertTrue(actions(CategoryController.class, "searchSystemCategory")
                .contains("SYSTEM_CATEGORY_READ"));
        assertTrue(actions(CategoryController.class, "searchSystemCategory")
                .contains("SYSTEM_CATEGORY_MANAGEMENT"));
        assertTrue(actions(CategoryController.class, "systemCategoryDetail")
                .contains("SYSTEM_CATEGORY_READ"));
        assertTrue(actions(CategoryController.class, "createSystemCategory")
                .contains("SYSTEM_CATEGORY_MANAGE"));
        assertTrue(actions(CategoryController.class, "updateSystemCategory")
                .contains("SYSTEM_CATEGORY_MANAGE"));
        assertTrue(actions(CategoryController.class, "changeSystemCategoryStatus")
                .contains("SYSTEM_CATEGORY_MANAGE"));
        assertFalse(actions(CategoryController.class, "createSystemCategory")
                .contains("SYSTEM_CATEGORY_READ"));
        assertFalse(actions(CategoryController.class, "createSystemCategory")
                .contains("CATEGORY_MANAGE"));
        assertFalse(actions(CategoryController.class, "searchSystemCategory")
                .contains("CATEGORY_READ"));
    }
}
