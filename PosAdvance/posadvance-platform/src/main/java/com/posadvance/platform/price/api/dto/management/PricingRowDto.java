package com.posadvance.platform.price.api.dto.management;

import com.posadvance.platform.product.api.UnitOfMeasureApi.SellingUnitOptionDto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Một dòng bảng giá theo cặp (sản phẩm, đơn vị bán) — Đợt 4
 * Commit 2b: giá hiệu lực + badge tầng thắng trong 4 tầng
 * (STORE_SCHEDULED/STORE_BASE/MERCHANT_SCHEDULED/MERCHANT_BASE),
 * lịch sắp tới, cờ editable/schedulable/disabledReason theo
 * WorkingContext, displayStatus (CONFIGURED/PRICE_NOT_CONFIGURED).
 * Giá 0 đã cấu hình: configured=true, effectivePrice=0; chưa cấu
 * hình: configured=false, effectivePrice=null, không bịa 0.
 * Constructor cũ giữ tương thích caller/test trước 2b.
 */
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
        String priceSource,
        boolean hasOverride,
        String priceStatus,
        LocalDateTime priceUpdatedAt,
        String restrictedStoreId,
        String productKind,
        Boolean trackInventory,
        String vatClassification,
        List<SellingUnitOptionDto> sellingUnits,
        String merchantId,
        boolean configured,
        String effectiveTier,
        String displayStatus,
        boolean editable,
        boolean schedulable,
        String disabledReason,
        NextSchedule nextSchedule,
        Long merchantBaseVersion,
        Long storeBaseVersion
) {
    /** Lịch giá sắp tới gần nhất của cặp (DRAFT/ACTIVE chưa kết thúc). */
    public record NextSchedule(
            String scheduleId,
            String storeId,
            BigDecimal price,
            Instant startsAt,
            Instant endsAt,
            String status,
            String displayStatus,
            Long version) {
    }

    /** Constructor tương thích 21 tham số (trước Commit 2b). */
    public PricingRowDto(
            String productId, String productName, String sku, String unitCode,
            String categoryId, String categoryName, String storeId,
            String productStatus, BigDecimal merchantBasePrice,
            BigDecimal storeBasePrice, BigDecimal effectivePrice,
            String currencyCode, String priceSource, boolean hasOverride,
            String priceStatus, LocalDateTime priceUpdatedAt,
            String restrictedStoreId, String productKind,
            Boolean trackInventory, String vatClassification,
            List<SellingUnitOptionDto> sellingUnits) {
        this(productId, productName, sku, unitCode, categoryId, categoryName,
                storeId, productStatus, merchantBasePrice, storeBasePrice,
                effectivePrice, currencyCode, priceSource, hasOverride,
                priceStatus, priceUpdatedAt, restrictedStoreId, productKind,
                trackInventory, vatClassification, sellingUnits,
                null, effectivePrice != null, priceSource,
                effectivePrice != null ? "CONFIGURED" : "PRICE_NOT_CONFIGURED",
                false, false, null, null, null, null);
    }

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
