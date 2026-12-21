package com.posadvance.platform.store.api.dto;

public record StoreSearchRequest(
        String keyword,
        StoreStatus status,
        InventoryTrackingMode trackingMode,
        boolean manageableLifecycleOnly) {

    public StoreSearchRequest(String keyword, StoreStatus status, InventoryTrackingMode trackingMode) {
        this(keyword, status, trackingMode, false);
    }
}
