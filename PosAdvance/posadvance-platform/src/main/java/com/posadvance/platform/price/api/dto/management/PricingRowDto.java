package com.posadvance.platform.price.api.dto.management;

import com.posadvance.platform.product.api.UnitOfMeasureApi.SellingUnitOptionDto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record PricingRowDto(
        String productId,
        String productName,
        String sku,
        String unitCode,
        String categoryId,
        String categoryName,
        String storeId,
        String productStatus,
        BigDecimal merchantBasePrice,
        BigDecimal storeBasePrice,
        BigDecimal effectivePrice,
        String currencyCode,
        String priceSource, // "STORE_OVERRIDE", "MERCHANT_BASE", "SYSTEM_BASE", "NONE", "STORE_SCOPE_MISMATCH"
        boolean hasOverride,
        String priceStatus,
        LocalDateTime priceUpdatedAt,
        String restrictedStoreId,
        String productKind,
        Boolean trackInventory,
        String vatClassification,
        List<SellingUnitOptionDto> sellingUnits
) {
    /** Constructor tương thích ngược 20 tham số (trước CP-02 sellingUnits). */
    public PricingRowDto(
            String productId,
            String productName,
            String sku,
            String unitCode,
            String categoryId,
            String categoryName,
            String storeId,
            String productStatus,
            BigDecimal merchantBasePrice,
            BigDecimal storeBasePrice,
            BigDecimal effectivePrice,
            String currencyCode,
            String priceSource,
            boolean hasOverride,
            String priceStatus,
            LocalDateTime priceUpdatedAt,
            String restrictedStoreId,
            String productKind,
            Boolean trackInventory,
            String vatClassification) {
        this(productId, productName, sku, unitCode, categoryId, categoryName, storeId, productStatus,
                merchantBasePrice, storeBasePrice, effectivePrice, currencyCode, priceSource, hasOverride,
                priceStatus, priceUpdatedAt, restrictedStoreId, productKind, trackInventory, vatClassification, List.of());
    }

    /** Constructor tương thích cho các caller/test cũ chưa truyền field POS Catalog V2. */
    public PricingRowDto(
            String productId,
            String productName,
            String sku,
            String unitCode,
            String categoryId,
            String categoryName,
            String storeId,
            String productStatus,
            BigDecimal merchantBasePrice,
            BigDecimal storeBasePrice,
            BigDecimal effectivePrice,
            String currencyCode,
            String priceSource,
            boolean hasOverride,
            String priceStatus,
            LocalDateTime priceUpdatedAt) {
        this(productId, productName, sku, unitCode, categoryId, categoryName, storeId, productStatus,
                merchantBasePrice, storeBasePrice, effectivePrice, currencyCode, priceSource, hasOverride,
                priceStatus, priceUpdatedAt, null, null, null, null, List.of());
    }
}

