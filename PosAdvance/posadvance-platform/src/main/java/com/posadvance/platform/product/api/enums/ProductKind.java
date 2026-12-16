package com.posadvance.platform.product.api.enums;

/**
 * Bản chất sản phẩm (DEC-ORD-01), độc lập với cờ theo dõi tồn kho
 * ({@code trackInventory} / {@link InventoryTrackingMode}) và phân loại kế toán.
 */
public enum ProductKind {
    GOODS,
    SERVICE
}
