package com.posadvance.platform.store.api.dto;

public record StoreSearchRequest(
        String keyword,
        StoreStatus status,
        InventoryTrackingMode trackingMode

) {
}