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

    /**
     * Gan/chuyen Category cho san pham Chuoi Kinh Doanh (Dot 3B Commit
     * 2c): merchantId la Chuoi da duoc caller xac minh tu WorkingContext
     * (ke ca GROUP_OWNER xuong cap Chuoi, actor.merchantId goc co the
     * null), khong phai tenant client khai. Module Category xac minh
     * lai san pham thuoc dung merchantId va Category chon duoc (SYSTEM
     * ACTIVE hoac rieng cua dung Chuoi) kem khoa FOR SHARE trong cung
     * transaction; caller da khoa Category truoc theo thu tu toan cuc
     * nen khoa lai cung hang khong tu deadlock. Dung mot assignment
     * cho moi Product: chua co thi tao, co roi thi chuyen, trung giu.
     */
    ProductCategoryDto upsertMerchantProductCategory(String merchantId,
            String productId, String categoryId, String actorMembershipId);
}
