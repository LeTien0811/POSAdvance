package com.posadvance.platform.price.api.dto.management;

import java.math.BigDecimal;

/** Một dòng xem trước bulk; storeId/unitCode cho bulk theo cặp (2b). */
public record BulkPriceItemPreviewDto(
        String productId,
        String productName,
        String sku,
        BigDecimal currentPrice,
        BigDecimal newPrice,
        BigDecimal diffAmount,
        BigDecimal diffPercent,
        boolean valid,
        String validationError,
        String storeId,
        String unitCode
) {
    public BulkPriceItemPreviewDto(String productId, String productName, String sku,
            BigDecimal currentPrice, BigDecimal newPrice, BigDecimal diffAmount,
            BigDecimal diffPercent, boolean valid, String validationError) {
        this(productId, productName, sku, currentPrice, newPrice, diffAmount,
                diffPercent, valid, validationError, null, null);
    }
}
