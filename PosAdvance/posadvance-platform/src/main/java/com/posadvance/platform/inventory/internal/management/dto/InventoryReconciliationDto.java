package com.posadvance.platform.inventory.internal.management.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * DTO đại diện cho kết quả đối soát độc lập tồn kho một sản phẩm tại một cửa hàng.
 */
public record InventoryReconciliationDto(
        String merchantId,
        String storeId,
        String storeName,
        String productId,
        String productName,
        String sku,
        String unitCode,
        BigDecimal currentOnHandQty,
        BigDecimal calculatedOnHandQty,
        BigDecimal difference,
        ReconciliationStatus status,
        boolean hasOpeningBalance,
        long movementCount,
        LocalDateTime reconciledAt,
        String details
) {}

