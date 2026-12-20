package com.posadvance.platform.inventory.internal.stock.service;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.product.api.enums.InventoryTrackingMode;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;

/**
 * Quy doi mot dong phieu nhap (6A-6a): so luong/gia von theo don vi giao dich
 * sang don vi co so, kem luat lo theo che do theo doi ton da pin.
 *
 * <p>Ham thuan de test khong can DB. Moi truong hop thieu chung cu deu
 * fail-closed bang ma loi ro rang, khong suy dien he so hay lo.</p>
 */
public final class StockReceiptPlanner {

    private StockReceiptPlanner() {
    }

    public record Plan(BigDecimal baseQuantity, BigDecimal baseUnitCost, boolean lotTracked) {
    }

    static void requireLotExpiry(String pickingPolicy, LocalDateTime expiryAt) {
        if ("FEFO".equals(pickingPolicy) && expiryAt == null) {
            throw new BusinessException("RECEIPT_LOT_EXPIRY_REQUIRED", HttpStatus.BAD_REQUEST);
        }
    }

    public static Plan plan(InventoryTrackingMode trackingMode,
                            BigDecimal quantityReceived,
                            BigDecimal unitCost,
                            BigDecimal conversionRate,
                            String lotCode,
                            LocalDateTime manufacturedAt,
                            LocalDateTime expiryAt,
                            LocalDateTime receivedAt) {
        if (trackingMode == null || quantityReceived == null || quantityReceived.signum() <= 0
                || unitCost == null || unitCost.signum() < 0
                || conversionRate == null || conversionRate.compareTo(BigDecimal.ONE) < 0) {
            throw new BusinessException("RECEIPT_LINE_INVALID", HttpStatus.BAD_REQUEST);
        }
        if (trackingMode == InventoryTrackingMode.UNTRACKED) {
            // SERVICE/khong theo doi ton khong sinh ton/movement gia.
            throw new BusinessException("RECEIPT_UNTRACKED_PRODUCT", HttpStatus.CONFLICT);
        }
        boolean lotTracked = trackingMode == InventoryTrackingMode.BATCH
                || trackingMode == InventoryTrackingMode.LOT_TRACKED;
        boolean hasLotCode = lotCode != null && !lotCode.isBlank();
        if (lotTracked && !hasLotCode) {
            throw new BusinessException("RECEIPT_LOT_CODE_REQUIRED", HttpStatus.BAD_REQUEST);
        }
        if (!lotTracked && hasLotCode) {
            throw new BusinessException("RECEIPT_LOT_NOT_APPLICABLE", HttpStatus.BAD_REQUEST);
        }
        if (manufacturedAt != null && expiryAt != null && !expiryAt.isAfter(manufacturedAt)) {
            throw new BusinessException("RECEIPT_LOT_EXPIRY_INVALID", HttpStatus.BAD_REQUEST);
        }
        if (lotTracked && expiryAt != null && receivedAt != null && !expiryAt.isAfter(receivedAt)) {
            // Khong nhap lo da het han vao ton ban duoc.
            throw new BusinessException("RECEIPT_LOT_EXPIRED", HttpStatus.CONFLICT);
        }
        BigDecimal baseQuantity = quantityReceived.multiply(conversionRate)
                .setScale(4, RoundingMode.HALF_UP);
        if (baseQuantity.signum() <= 0) {
            throw new BusinessException("RECEIPT_QUANTITY_TOO_SMALL", HttpStatus.BAD_REQUEST);
        }
        BigDecimal baseUnitCost = unitCost.divide(conversionRate, 4, RoundingMode.HALF_UP);
        return new Plan(baseQuantity, baseUnitCost, lotTracked);
    }
}
