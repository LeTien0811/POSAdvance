package com.posadvance.platform.product.internal.service;

import com.posadvance.platform.product.api.MerchantProductCategoryApi;
import com.posadvance.platform.product.api.ProductCategoryDependencyApi;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ủy quyền tương thích cho contract cũ (Commit 2a Category đợt 1).
 * Trước đây class này là nơi duy nhất đọc/ghi mirror
 * catalog_schema.merchant_products.category_id cho count/reassign;
 * logic đó đã xóa, mọi đếm/chuyển đi qua
 * {@link ProductCategoryDependencyApi} trên ProductCategoryAssignment
 * canonical. Cột vật lý merchant_products.category_id chưa DROP trong
 * commit này: view catalog_schema.merchant_products (SELECT *) còn
 * phụ thuộc và caller ngoài repo chưa chứng minh được; bảng vẫn còn
 * caller product_type/store-selling nên chỉ báo Owner, không duy trì
 * hai nguồn lặng lẽ.
 */
@Service
@RequiredArgsConstructor
public class MerchantProductCategoryApiImpl implements MerchantProductCategoryApi {

    private final ProductCategoryDependencyApi productCategoryDependencyApi;

    @Override
    @Transactional(readOnly = true)
    public long countByMerchantAndCategory(String merchantId, String categoryId) {
        return productCategoryDependencyApi
                .countMerchantProductsByCategory(merchantId, categoryId)
                .totalCount();
    }

    @Override
    @Transactional
    public int reassignCategory(String merchantId, String fromCategoryId,
                                String toCategoryId, String actorMembershipId) {
        return productCategoryDependencyApi.reassignAllMerchantProducts(
                merchantId, fromCategoryId, toCategoryId);
    }
}
