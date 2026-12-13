package com.posadvance.platform.inventory.internal.management.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * DTO tổng hợp các loại chứng từ kho (Phiếu nhập, xuất, chuyển, kiểm) trên một giao diện hợp nhất.
 */
public record UnifiedStockDocumentDto(
        String id,
        StockDocumentType documentType,
        String documentNumber,
        String storeId,
        String storeName,
        String targetStoreId,      // Áp dụng cho TRANSFER
        String targetStoreName,    // Áp dụng cho TRANSFER
        String status,
        int totalItems,
        BigDecimal totalQuantity,
        BigDecimal totalAmount,
        String reason,
        String createdByMembershipId,
        String createdByName,
        LocalDateTime createdAt
) {}

