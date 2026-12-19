package com.posadvance.platform.price.api.dto.management;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.util.List;

public record BulkPriceAdjustmentRequest(
        String scope, // "MERCHANT" or "STORE"

        String storeId, // required if scope == STORE

        BulkAdjustmentType adjustmentType,

        BigDecimal adjustmentValue,

        BulkRoundingMode roundingMode,

        List<String> productIds,

        String reason,

        /**
         * Bulk theo cặp sản phẩm/đơn vị (Đợt 4 Commit 2b, tối đa
         * 100): mỗi item một (storeId nullable = Chuỗi, productId,
         * unitCode, newPrice, expectedVersion). Có items thì
         * scope/storeId/productIds/adjustment* của contract cũ được
         * bỏ qua; trùng (storeId, productId, unitCode) trong lô
         * 400 DUPLICATE_BULK_KEY, một cặp lỗi rollback toàn lô.
         */
        List<BulkPriceItem> items
) {
    public record BulkPriceItem(
            String storeId,
            String productId,
            String unitCode,
            BigDecimal newPrice,
            Long expectedVersion) {
    }

    public BulkPriceAdjustmentRequest {
        if (roundingMode == null) {
            roundingMode = BulkRoundingMode.NONE;
        }
    }

    /** Constructor tương thích contract bulk cũ (theo productIds). */
    public BulkPriceAdjustmentRequest(String scope, String storeId,
            BulkAdjustmentType adjustmentType, BigDecimal adjustmentValue,
            BulkRoundingMode roundingMode, List<String> productIds, String reason) {
        this(scope, storeId, adjustmentType, adjustmentValue, roundingMode,
                productIds, reason, null);
    }
}

