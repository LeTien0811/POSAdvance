package com.posadvance.platform.product.api;

/**
 * Contract công khai của module Product (chủ sở hữu bảng merchant_products)
 * cho các module khác cần đếm/chuyển sản phẩm theo danh mục.
 * Module ngoài không được truy cập trực tiếp catalog_schema.merchant_products.
 */
public interface MerchantProductCategoryApi {

    /** Đếm sản phẩm của Merchant đang gán vào danh mục. */
    long countByMerchantAndCategory(String merchantId, String categoryId);

    /**
     * Chuyển toàn bộ sản phẩm của Merchant từ danh mục cũ sang danh mục mới
     * trong transaction của caller; trả số sản phẩm đã chuyển.
     */
    int reassignCategory(String merchantId, String fromCategoryId,
                         String toCategoryId, String actorMembershipId);
}
