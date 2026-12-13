package com.posadvance.platform.inventory.internal.management.dto;

import java.math.BigDecimal;

/**
 * Chi tiết dòng sản phẩm trong chứng từ kho, đã hydrat hóa tên SP, SKU và ĐVT.
 */
public record StockDocumentItemDto(
        String itemId,
        String productId,
        String productName,
        String sku,
        String unitCode,
        BigDecimal quantity,
        BigDecimal unitCost,
        BigDecimal totalCost,
        String notes
) {}

