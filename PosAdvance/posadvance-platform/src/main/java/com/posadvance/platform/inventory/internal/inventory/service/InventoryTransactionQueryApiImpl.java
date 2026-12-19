package com.posadvance.platform.inventory.internal.inventory.service;

import com.posadvance.platform.inventory.api.InventoryTransactionQueryApi;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * EXISTS/COUNT giao dịch tồn kho trên catalog_schema của chính module
 * inventory (index V5_144: inventory_movements(merchant_id,
 * merchant_product_id), inventory_balances(merchant_id,
 * merchant_product_id)). merchant_product_id chứa product_id (khóa
 * liên module giữ nguyên toàn Đợt 3B).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class InventoryTransactionQueryApiImpl implements InventoryTransactionQueryApi {

    private final JdbcTemplate jdbc;

    @Override
    public boolean hasAnyTransactionForProduct(String merchantId, String productId) {
        if (isBlank(merchantId) || isBlank(productId)) {
            return false;
        }
        Boolean exists = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM catalog_schema.inventory_movements
                               WHERE merchant_id = ? AND merchant_product_id = ?)
                    OR EXISTS (SELECT 1 FROM catalog_schema.inventory_balances
                               WHERE merchant_id = ? AND merchant_product_id = ?
                                 AND on_hand_qty <> 0)
                """, Boolean.class,
                merchantId.trim(), productId.trim(),
                merchantId.trim(), productId.trim());
        return Boolean.TRUE.equals(exists);
    }

    @Override
    public boolean hasAnyTransactionForProductUom(
            String merchantId, String productId, String uomCode) {
        // Movement chua luu uom_code: fallback product-level fail-closed,
        // moi dong quy doi coi nhu da phat sinh khi Product co giao dich.
        if (isBlank(uomCode)) {
            return false;
        }
        return hasAnyTransactionForProduct(merchantId, productId);
    }

    @Override
    public long countInventoryDependencies(String merchantId, String productId) {
        if (isBlank(merchantId) || isBlank(productId)) {
            return 0L;
        }
        Long count = jdbc.queryForObject("""
                SELECT (SELECT count(*) FROM catalog_schema.inventory_movements
                        WHERE merchant_id = ? AND merchant_product_id = ?)
                     + (SELECT count(*) FROM catalog_schema.inventory_balances
                        WHERE merchant_id = ? AND merchant_product_id = ?
                          AND on_hand_qty <> 0)
                """, Long.class,
                merchantId.trim(), productId.trim(),
                merchantId.trim(), productId.trim());
        return count == null ? 0L : count;
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
