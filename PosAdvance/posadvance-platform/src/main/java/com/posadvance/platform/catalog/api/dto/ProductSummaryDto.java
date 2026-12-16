package com.posadvance.platform.catalog.api.dto;

import java.util.Objects;

/**
 * Merchant-scoped Product projection required by Inventory, Order and Price.
 *
 * <p>Product belongs to exactly one Merchant and exactly one Category.
 * {@code storeId} is nullable legacy scope evidence: current Product rules
 * make the catalog Merchant-wide, so a non-null value must be treated by
 * consumers as a restriction to that Store, never as proof of access.
 * {@code sourceTemplateId} is the optional initial/system Product source.
 * Required projection fields are validated so an incomplete adapter fails
 * instead of silently presenting unknown Category/tracking/status data.</p>
 */
public record ProductSummaryDto(
        String productId,
        String merchantId,
        String storeId,
        String categoryId,
        String name,
        String sku,
        String unitCode,
        Boolean trackInventory,
        String status,
        String sourceTemplateId,
        String productKind,
        String vatClassification) {

    public ProductSummaryDto(
            String productId,
            String merchantId,
            String storeId,
            String categoryId,
            String name,
            String sku,
            String unitCode,
            Boolean trackInventory,
            String status,
            String sourceTemplateId) {
        this(productId, merchantId, storeId, categoryId, name, sku, unitCode,
                trackInventory, status, sourceTemplateId, null, null);
    }

    public ProductSummaryDto {
        requireText(productId, "productId");
        requireText(merchantId, "merchantId");
        requireText(categoryId, "categoryId");
        requireText(name, "name");
        requireText(unitCode, "unitCode");
        Objects.requireNonNull(trackInventory, "trackInventory");
        if (!"ACTIVE".equals(status) && !"INACTIVE".equals(status)) {
            throw new IllegalArgumentException("status must be ACTIVE or INACTIVE");
        }
        if (productKind != null && !"GOODS".equals(productKind) && !"SERVICE".equals(productKind)) {
            throw new IllegalArgumentException("productKind must be GOODS, SERVICE, or null");
        }
    }

    public boolean isActive() {
        return "ACTIVE".equals(status);
    }

    /** Alias used by existing Price call sites. */
    public String getSourceTemplateId() {
        return sourceTemplateId;
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " is required");
        }
    }
}
