package com.posadvance.platform.category.api;

import com.posadvance.platform.category.api.dto.CategoryReplacementPreview;
import com.posadvance.platform.category.api.dto.CategoryResponse;
import com.posadvance.platform.category.api.dto.ManagerCategoryMerchantRequest;

public interface CategoryWriteApi {

    void useInitialCategory(String categoryId);

    CategoryResponse createCategory(ManagerCategoryMerchantRequest request);

    CategoryResponse updateCategory(ManagerCategoryMerchantRequest request, String categoryId);

    void inActiveCategory(String categoryId);

    void activeCategory(String categoryId);

    /** Đếm sản phẩm sẽ bị chuyển khi thay thế, không thay đổi dữ liệu. */
    CategoryReplacementPreview previewReplacement(String categoryId);

    /** Chuyển sản phẩm của Merchant sang danh mục thay thế, trả số sản phẩm đã chuyển. */
    int replaceAndInactivate(String categoryId, String replacementCategoryId);

    /**
     * Khóa hàng danh mục FOR SHARE (PESSIMISTIC_READ, Commit 2a đổi từ
     * FOR UPDATE) trong transaction hiện tại và kiểm tra danh mục thuộc
     * Merchant (hoặc SYSTEM dùng trực tiếp) và đang ACTIVE. Module gán
     * sản phẩm gọi trước khi khóa/ghi Product và assignment (thứ tự
     * Category -&gt; Product chống AB-BA); khóa giữ tới khi transaction
     * kết thúc nên tắt/thay thế danh mục (FOR UPDATE) không chen giữa,
     * nhưng nhiều request cùng gắn Category SYSTEM không xếp hàng.
     * Contract đầy đủ gồm requireSystemOnly ở
     * CategoryQueryApi.lockAndValidateSelectableCategory.
     */
    void lockActiveCategory(String merchantId, String categoryId);
}
