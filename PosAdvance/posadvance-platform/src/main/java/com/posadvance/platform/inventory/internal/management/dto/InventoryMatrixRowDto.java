package com.posadvance.platform.inventory.internal.management.dto;

import java.math.BigDecimal;
import java.util.Map;

/**
 * Composite DTO cho dòng dữ liệu Ma trận tồn kho đa chi nhánh (tối đa 10 cửa hàng).
 */
public record InventoryMatrixRowDto(
        String productId,
        String productName,
        String sku,
        String unitCode,
        String categoryId,
        String categoryName,
        BigDecimal totalSelectedOnHand,
        BigDecimal totalSelectedAvailable,
        BigDecimal totalMerchantOnHand,
        Map<String, StoreStockSummaryDto> storeStocks
) {
    // Backwards-compatible accessor for totalOnHand
    public BigDecimal totalOnHand() {
        return totalSelectedOnHand;
    }

    // Backwards-compatible accessor for totalAvailable
    public BigDecimal totalAvailable() {
        return totalSelectedAvailable;
    }

    public InventoryMatrixRowDto(
            String productId,
            String productName,
            String sku,
            String unitCode,
            String categoryId,
            String categoryName,
            BigDecimal totalSelectedOnHand,
            BigDecimal totalSelectedAvailable,
            Map<String, StoreStockSummaryDto> storeStocks) {
        this(productId, productName, sku, unitCode, categoryId, categoryName,
                totalSelectedOnHand, totalSelectedAvailable, null, storeStocks);
    }
}

