package com.posadvance.platform.category.api;

import com.posadvance.platform.category.api.dto.ProductCategoryDto;

public interface ProductCategoryAssignmentWriteApi {
    ProductCategoryDto createProductAssignmnent(String productId, String categoryId);

    ProductCategoryDto updateProductAssignmnent(ProductCategoryDto request);

    /**
     * Gan/chuyen Category SYSTEM cho mau san pham SYSTEM (Dot 3B
     * Commit 2b): actor bat buoc mien SYSTEM fail-closed, Category
     * phai da duoc caller khoa FOR SHARE + xac minh SYSTEM/ACTIVE qua
     * CategoryQueryApi.lockAndValidateSystemCategory trong cung
     * transaction va truoc khi khoa Product. Caller (module product)
     * da xac minh product la mau initial_product=true va khoa dong
     * Product (hoac vua insert trong cung transaction). Dung mot
     * assignment cho moi Product: chua co thi tao, co roi thi chuyen
     * categoryId, trung thi giu nguyen.
     */
    ProductCategoryDto upsertSystemProductCategory(String productId, String categoryId);
}
