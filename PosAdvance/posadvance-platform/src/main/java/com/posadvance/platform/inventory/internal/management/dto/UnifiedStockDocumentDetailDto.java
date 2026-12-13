package com.posadvance.platform.inventory.internal.management.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Chi tiết toàn diện chứng từ kho bao gồm header và danh sách dòng sản phẩm đã hydrat hóa.
 */
public record UnifiedStockDocumentDetailDto(
        String id,
        StockDocumentType documentType,
        String documentNumber,
        String storeId,
        String storeName,
        String targetStoreId,
        String targetStoreName,
        String status,
        int totalItems,
        BigDecimal totalQuantity,
        BigDecimal totalAmount,
        String reason,
        String createdByMembershipId,
        String createdByName,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        List<StockDocumentItemDto> items
) {}

