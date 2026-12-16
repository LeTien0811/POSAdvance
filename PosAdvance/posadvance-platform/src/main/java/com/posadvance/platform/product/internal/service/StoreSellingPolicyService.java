package com.posadvance.platform.product.internal.service;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Store Selling Policy: bật/tắt bán từng Product tại từng Store.
 * Merchant luôn từ WorkingContext; mặc định không có dòng là được bán.
 */
@Service
@RequiredArgsConstructor
public class StoreSellingPolicyService implements com.posadvance.platform.product.api.StoreSellingPolicyApi {
    private final JdbcTemplate jdbc;

    public record SellingSetting(UUID storeId, UUID merchantProductId, boolean sellingEnabled) {}
    public record UpdateSelling(UUID storeId, UUID merchantProductId, boolean sellingEnabled) {}

    public List<SellingSetting> list(UUID merchantId, UUID storeId) {
        return jdbc.query("""
                SELECT store_id, merchant_product_id, selling_enabled
                FROM catalog_schema.store_product_selling_settings
                WHERE merchant_id = ? AND store_id = ? ORDER BY merchant_product_id
                """, (rs, i) -> new SellingSetting(rs.getObject(1, UUID.class),
                        rs.getObject(2, UUID.class), rs.getBoolean(3)), merchantId, storeId);
    }

    @Transactional
    public SellingSetting update(UUID merchantId, UUID membershipId, UpdateSelling req) {
        jdbc.update("""
                INSERT INTO catalog_schema.store_product_selling_settings
                    (merchant_id, store_id, merchant_product_id, selling_enabled, updated_by_membership_id)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (merchant_id, store_id, merchant_product_id)
                DO UPDATE SET selling_enabled = EXCLUDED.selling_enabled,
                              updated_by_membership_id = EXCLUDED.updated_by_membership_id,
                              updated_at = now()
                """, merchantId, req.storeId(), req.merchantProductId(), req.sellingEnabled(), membershipId);
        return new SellingSetting(req.storeId(), req.merchantProductId(), req.sellingEnabled());
    }

    /** POS/checkout gọi trước khi bán: chỉ chặn khi có dòng tắt tường minh. */
    @Override public boolean isSellingEnabled(UUID merchantId, UUID storeId, UUID merchantProductId) {
        if (merchantId==null||storeId==null||merchantProductId==null) return false;
        List<Boolean> rows = jdbc.queryForList("""
                SELECT selling_enabled FROM catalog_schema.store_product_selling_settings
                WHERE merchant_id = ? AND store_id = ? AND merchant_product_id = ?
                """, Boolean.class, merchantId, storeId, merchantProductId);
        return rows.isEmpty() || Boolean.TRUE.equals(rows.get(0));
    }
}
