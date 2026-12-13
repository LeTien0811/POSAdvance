package com.posadvance.platform.store.internal.utils;

import java.time.LocalDateTime;

import com.posadvance.platform.common.utils.EnumUtils;
import com.posadvance.platform.store.api.dto.InventoryTrackingMode;
import com.posadvance.platform.store.api.dto.StoreStatus;
import com.posadvance.platform.store.api.dto.StoreSummaryDto;

public class StoreUtils {

    public static StoreSummaryDto mapToResponse(
            String storeId,
            String storeName,
            String storeAddress,
            String storePhone,
            String storeType,
            String status,
            String receiptHeader,
            String receiptFooter,
            String timeZoneId,
            String inventoryTrackingMode,
            Long storeVersion,
            LocalDateTime createdBy,
            LocalDateTime updateBy,
            LocalDateTime createdAt,
            LocalDateTime updatedAt) {
        InventoryTrackingMode mode = null;
        if (inventoryTrackingMode != null) {
            mode = EnumUtils.fromString(InventoryTrackingMode.class, inventoryTrackingMode);
        }
        return new StoreSummaryDto(
                storeId,
                storeName,
                storeAddress,
                storePhone,
                storeType,
                EnumUtils.fromString(StoreStatus.class, status),
                receiptHeader,
                receiptFooter,
                timeZoneId,
                mode,
                storeVersion,
                createdBy,
                updateBy,
                createdAt,
                updatedAt);
    }
}
