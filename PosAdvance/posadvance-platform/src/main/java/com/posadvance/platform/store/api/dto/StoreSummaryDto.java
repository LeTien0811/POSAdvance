package com.posadvance.platform.store.api.dto;

import java.time.LocalDateTime;

public record StoreSummaryDto(
        String storeId,
        String storeName,
        String storeAddress,
        String storePhone,
        String storeType,
        StoreStatus status,
        String receiptHeader,
        String receiptFooter,
        String timeZoneId,
        InventoryTrackingMode inventoryTrackingMode,
        Long storeVersion,
        LocalDateTime createdBy,
        LocalDateTime updateBy,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}
