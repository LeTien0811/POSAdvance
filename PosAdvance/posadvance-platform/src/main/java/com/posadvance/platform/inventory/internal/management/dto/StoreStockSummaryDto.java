package com.posadvance.platform.inventory.internal.management.dto;

import java.math.BigDecimal;

/**
 * Trạng thái và số lượng tồn kho của 1 sản phẩm tại một cửa hàng cụ thể trong Ma trận đa chi nhánh.
 */
public record StoreStockSummaryDto(
        String storeId,
        String storeName,
        BigDecimal onHandQuantity,
        BigDecimal reservedQuantity,
        BigDecimal availableQuantity,
        InventoryStockStatus stockStatus,
        String trackingMode
) {}

