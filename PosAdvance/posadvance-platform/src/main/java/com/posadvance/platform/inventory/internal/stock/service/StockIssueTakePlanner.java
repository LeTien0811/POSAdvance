package com.posadvance.platform.inventory.internal.stock.service;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.product.api.enums.InventoryTrackingMode;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Quy doi + phan bo lo cho phieu xuat va kiem ke (6A-6c).
 *
 * <p>Ham thuan de test khong can DB. So khai theo don vi giao dich, ton
 * tru/cong theo don vi co so. Khac dieu chuyen/ban hang: xuat huy/ tra NCC
 * va kiem ke thieu la chung tu vat ly nen lo het han van duoc tru (khong
 * de hang het han ket trong ton), nhung chi tren phan kha dung
 * onHand - reserved de khong lay phan POS dang giu HELD.</p>
 */
public final class StockIssueTakePlanner {

    private StockIssueTakePlanner() {
    }

    public record Plan(BigDecimal baseQuantity, boolean lotTracked) {
    }

    public record LotCandidate(String lotId, String lotCode, String status,
                               BigDecimal availableQuantity, BigDecimal unitCost,
                               LocalDateTime expiryAt, LocalDateTime receivedAt) {
    }

    public record LotAllocation(LotCandidate lot, BigDecimal baseQuantity) {
    }

    /** Phieu xuat: so luong giao dich phai duong. */
    public static Plan planIssue(InventoryTrackingMode trackingMode, BigDecimal quantity,
                                 BigDecimal conversionRate, String lotCode) {
        return plan("ISSUE", trackingMode, quantity, conversionRate, lotCode, false);
    }

    /** Kiem ke: so thuc te giao dich duoc phep bang 0 (kiem thay het hang). */
    public static Plan planTake(InventoryTrackingMode trackingMode, BigDecimal actualQuantity,
                                BigDecimal conversionRate, String lotCode) {
        return plan("STOCK_TAKE", trackingMode, actualQuantity, conversionRate, lotCode, true);
    }

    private static Plan plan(String prefix, InventoryTrackingMode trackingMode,
                             BigDecimal quantity, BigDecimal conversionRate,
                             String lotCode, boolean allowZero) {
        if (trackingMode == null || quantity == null
                || quantity.signum() < 0 || (!allowZero && quantity.signum() == 0)
                || quantity.stripTrailingZeros().scale() > 4
                || conversionRate == null || conversionRate.compareTo(BigDecimal.ONE) < 0) {
            throw new BusinessException(prefix + "_LINE_INVALID", HttpStatus.BAD_REQUEST);
        }
        if (trackingMode == InventoryTrackingMode.UNTRACKED) {
            throw new BusinessException(prefix + "_UNTRACKED_PRODUCT", HttpStatus.CONFLICT);
        }
        boolean lotTracked = trackingMode == InventoryTrackingMode.BATCH
                || trackingMode == InventoryTrackingMode.LOT_TRACKED;
        if (!lotTracked && lotCode != null && !lotCode.isBlank()) {
            throw new BusinessException(prefix + "_LOT_NOT_APPLICABLE", HttpStatus.BAD_REQUEST);
        }
        BigDecimal baseQuantity = quantity.multiply(conversionRate)
                .setScale(4, RoundingMode.HALF_UP);
        if (!allowZero && baseQuantity.signum() <= 0) {
            throw new BusinessException(prefix + "_QUANTITY_TOO_SMALL", HttpStatus.BAD_REQUEST);
        }
        return new Plan(baseQuantity, lotTracked);
    }

    public static void requirePickingPolicy(String prefix, String pickingPolicy) {
        if (!"FEFO".equals(pickingPolicy) && !"FIFO".equals(pickingPolicy)) {
            throw new BusinessException(prefix + "_PICKING_POLICY_REQUIRED", HttpStatus.CONFLICT);
        }
    }

    /**
     * Phan bo so giam theo lo FEFO/FIFO (lo het han tru truoc theo FEFO vi
     * han dung som nhat). Chi dinh lotCode thi chi lay dung lo do.
     */
    public static List<LotAllocation> allocateDecrease(String prefix,
                                                       List<LotCandidate> candidates,
                                                       String pickingPolicy,
                                                       BigDecimal baseQuantity,
                                                       String explicitLotCode) {
        requirePickingPolicy(prefix, pickingPolicy);
        if (baseQuantity == null || baseQuantity.signum() <= 0) {
            throw new BusinessException(prefix + "_LINE_INVALID", HttpStatus.BAD_REQUEST);
        }
        String explicit = explicitLotCode == null || explicitLotCode.isBlank()
                ? null : explicitLotCode.trim();
        Comparator<LotCandidate> order = Comparator
                .comparing(LotCandidate::receivedAt,
                        Comparator.nullsLast(Comparator.naturalOrder()));
        if ("FEFO".equals(pickingPolicy)) {
            order = Comparator.comparing(LotCandidate::expiryAt,
                    Comparator.nullsLast(Comparator.naturalOrder())).thenComparing(order);
        }
        List<LotCandidate> available = (candidates == null ? List.<LotCandidate>of() : candidates)
                .stream()
                .filter(lot -> explicit == null || explicit.equals(lot.lotCode()))
                .filter(lot -> "ACTIVE".equals(lot.status())
                        || "EXPIRED".equals(lot.status())
                        || "QUARANTINE".equals(lot.status()))
                .filter(lot -> lot.availableQuantity() != null
                        && lot.availableQuantity().signum() > 0)
                .filter(lot -> lot.unitCost() != null && lot.unitCost().signum() >= 0)
                .sorted(order.thenComparing(LotCandidate::lotId))
                .toList();

        List<LotAllocation> result = new ArrayList<>();
        BigDecimal remaining = baseQuantity;
        for (LotCandidate lot : available) {
            if (remaining.signum() == 0) break;
            BigDecimal take = remaining.min(lot.availableQuantity());
            result.add(new LotAllocation(lot, take));
            remaining = remaining.subtract(take);
        }
        if (remaining.signum() != 0) {
            throw new BusinessException(prefix + "_INSUFFICIENT_LOTS", HttpStatus.CONFLICT);
        }
        return result;
    }
}
