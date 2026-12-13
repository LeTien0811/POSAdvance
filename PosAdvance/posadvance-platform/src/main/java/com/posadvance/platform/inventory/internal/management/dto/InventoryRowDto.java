package com.posadvance.platform.inventory.internal.management.dto;

import java.math.BigDecimal;

/**
 * Composite Read DTO cho từng dòng bảng dữ liệu tồn kho (Merchant hoặc Store View).
 * Không phụ thuộc frontend và tối ưu hoàn toàn cho hiển thị ERP/POS.
 */
public record InventoryRowDto(
        String productId,
        String productName,
        String sku,
        String barcode,
        String unitCode,
        String categoryId,
        String categoryName,
        String scope,             // "MERCHANT_WIDE" hoặc "STORE_SPECIFIC"
        String storeId,           // null nếu là MERCHANT_WIDE
        String storeName,         // Tên cửa hàng nếu là Store view hoặc Store-specific
        BigDecimal onHandQuantity,
        BigDecimal reservedQuantity,
        BigDecimal availableQuantity,
        String trackingMode,      // "TRACKED" hoặc "UNTRACKED"
        InventoryStockStatus stockStatus,
        BigDecimal lowStockThreshold,
        BigDecimal averageUnitCost
) {}

