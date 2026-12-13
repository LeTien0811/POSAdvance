package com.posadvance.platform.inventory.api.dto;

import java.math.BigDecimal;

/**
 * Public command for requesting stock deduction for sale.
 */
public record StockDeductCommand(
        String merchantId,
        String storeId,
        String productId,
        BigDecimal quantity
) {
    public StockDeductCommand(String merchantId, String storeId, String productId, int quantity) {
        this(merchantId, storeId, productId, BigDecimal.valueOf(quantity));
    }

    public String variantId() {
        return productId;
    }
}
