package com.posadvance.platform.product.internal.service;

import com.posadvance.platform.product.api.MerchantProductCategoryApi;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Triển khai phía Product: nơi duy nhất chạm catalog_schema.merchant_products
 * cho luồng thay thế danh mục. Merchant luôn do caller lấy từ WorkingContext.
 */
@Service
@RequiredArgsConstructor
public class MerchantProductCategoryApiImpl implements MerchantProductCategoryApi {

    private final JdbcTemplate jdbcTemplate;

    @Override
    @Transactional(readOnly = true)
    public long countByMerchantAndCategory(String merchantId, String categoryId) {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM catalog_schema.merchant_products "
                        + "WHERE merchant_id = ? AND category_id = ?",
                Long.class, merchantId, categoryId);
        return count == null ? 0L : count;
    }

    @Override
    @Transactional
    public int reassignCategory(String merchantId, String fromCategoryId,
                                String toCategoryId, String actorMembershipId) {
        return jdbcTemplate.update(
                "UPDATE catalog_schema.merchant_products SET category_id = ?, "
                        + "updated_by_membership_id = ?, version = version + 1 "
                        + "WHERE merchant_id = ? AND category_id = ?",
                toCategoryId, actorMembershipId, merchantId, fromCategoryId);
    }
}
