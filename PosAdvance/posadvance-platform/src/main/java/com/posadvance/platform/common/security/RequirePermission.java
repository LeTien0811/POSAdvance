package com.posadvance.platform.common.security;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Khai báo quyền cho method public được gọi qua Spring proxy.
 * Các mã action phân cách bằng dấu phẩy có nghĩa ANY: chỉ cần một quyền hợp lệ.
 * Lời gọi nội bộ trong cùng bean không đi qua proxy và không được bảo vệ bởi
 * annotation này. Module sở hữu tài nguyên vẫn phải kiểm tra phạm vi tài nguyên;
 * thao tác ghi cần kiểm tra lại quyền và khóa trong transaction khi cần.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface RequirePermission {

    /**
     * Mã hành động cần kiểm tra (ví dụ: CATEGORY_MANAGEMENT, PRODUCT_MANAGEMENT,
     * STOCK_RECEIPT_MANAGEMENT).
     */
    String action();

    /**
     * Loại tài nguyên (ví dụ: CATEGORY, PRODUCT, INVENTORY, STORE_PRODUCT).
     */
    String resourceType() default "";

    /**
     * Tên tham số method chứa Resource ID (ví dụ: "id", "categoryId", "productId").
     */
    String resourceIdParam() default "";

    /**
     * Tên tham số method chứa Store ID (ví dụ: "storeId").
     */
    String storeIdParam() default "";
}
