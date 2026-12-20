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
 * Quy doi dong dieu chuyen va phan bo lo nguon (6A-6b).
 *
 * <p>Ham thuan de test khong can DB: so luong khai theo don vi giao dich,
 * ton tru/cong theo don vi co so; hang theo lo phan bo FEFO/FIFO tren phan
 * kha dung (onHand - reserved) va khong lay lo het han/khong ACTIVE.</p>
 */
public final class StockTransferPlanner {

    private StockTransferPlanner() {
    }

    public record Plan(BigDecimal baseQuantity, boolean lotTracked) {
    }

    public record LotCandidate(String lotId, String lotCode, String status,
                               BigDecimal availableQuantity, BigDecimal unitCost,
                               LocalDateTime manufacturedAt, LocalDateTime expiryAt,
                               LocalDateTime receivedAt) {
    }

    public record LotAllocation(LotCandidate lot, BigDecimal baseQuantity) {
    }

    public record RemainingAllocation(String allocationId, BigDecimal remainingQuantity) {
    }

    public record ReceiveChunk(String allocationId, BigDecimal baseQuantity) {
    }

    public static Plan plan(InventoryTrackingMode trackingMode,
                            BigDecimal quantity,
                            BigDecimal conversionRate,
                            String lotCode) {
        if (trackingMode == null || quantity == null || quantity.signum() <= 0
                || quantity.stripTrailingZeros().scale() > 4
                || conversionRate == null || conversionRate.compareTo(BigDecimal.ONE) < 0) {
            throw new BusinessException("TRANSFER_LINE_INVALID", HttpStatus.BAD_REQUEST);
        }
        if (trackingMode == InventoryTrackingMode.UNTRACKED) {
            throw new BusinessException("TRANSFER_UNTRACKED_PRODUCT", HttpStatus.CONFLICT);
        }
        boolean lotTracked = trackingMode == InventoryTrackingMode.BATCH
                || trackingMode == InventoryTrackingMode.LOT_TRACKED;
        if (!lotTracked && lotCode != null && !lotCode.isBlank()) {
            throw new BusinessException("TRANSFER_LOT_NOT_APPLICABLE", HttpStatus.BAD_REQUEST);
        }
        BigDecimal baseQuantity = quantity.multiply(conversionRate)
                .setScale(4, RoundingMode.HALF_UP);
        if (baseQuantity.signum() <= 0) {
            throw new BusinessException("TRANSFER_QUANTITY_TOO_SMALL", HttpStatus.BAD_REQUEST);
        }
        return new Plan(baseQuantity, lotTracked);
    }

    public static void requirePickingPolicy(String pickingPolicy) {
        if (!"FEFO".equals(pickingPolicy) && !"FIFO".equals(pickingPolicy)) {
            throw new BusinessException("TRANSFER_PICKING_POLICY_REQUIRED", HttpStatus.CONFLICT);
        }
    }

    public static List<LotAllocation> allocateLots(List<LotCandidate> candidates,
                                                   String pickingPolicy,
                                                   BigDecimal baseQuantity,
                                                   String explicitLotCode,
                                                   LocalDateTime dispatchedAt) {
        requirePickingPolicy(pickingPolicy);
        if (baseQuantity == null || baseQuantity.signum() <= 0 || dispatchedAt == null) {
            throw new BusinessException("TRANSFER_LINE_INVALID", HttpStatus.BAD_REQUEST);
        }
        String explicit = explicitLotCode == null || explicitLotCode.isBlank()
                ? null : explicitLotCode.trim();
        List<LotCandidate> pool = candidates == null ? List.of() : candidates.stream()
                .filter(lot -> explicit == null || explicit.equals(lot.lotCode()))
                .toList();
        if (explicit != null && pool.stream().anyMatch(lot ->
                lot.expiryAt() != null && !lot.expiryAt().isAfter(dispatchedAt))) {
            throw new BusinessException("TRANSFER_LOT_EXPIRED", HttpStatus.CONFLICT);
        }
        Comparator<LotCandidate> order = Comparator
                .comparing(LotCandidate::receivedAt,
                        Comparator.nullsLast(Comparator.naturalOrder()));
        if ("FEFO".equals(pickingPolicy)) {
            order = Comparator.comparing(LotCandidate::expiryAt,
                    Comparator.nullsLast(Comparator.naturalOrder())).thenComparing(order);
        }
        List<LotCandidate> available = pool.stream()
                .filter(lot -> "ACTIVE".equals(lot.status()))
                .filter(lot -> lot.expiryAt() == null || lot.expiryAt().isAfter(dispatchedAt))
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
            throw new BusinessException("TRANSFER_INSUFFICIENT_LOTS", HttpStatus.CONFLICT);
        }
        return result;
    }

    /** Chia so nhan tung phan theo dung thu tu allocation da xuat. */
    public static List<ReceiveChunk> receiveChunks(List<RemainingAllocation> allocations,
                                                   BigDecimal receivedBaseQuantity) {
        if (receivedBaseQuantity == null || receivedBaseQuantity.signum() <= 0
                || receivedBaseQuantity.stripTrailingZeros().scale() > 4) {
            throw new BusinessException("TRANSFER_RECEIVE_QUANTITY_INVALID", HttpStatus.BAD_REQUEST);
        }
        BigDecimal remainingTotal = allocations == null ? BigDecimal.ZERO : allocations.stream()
                .map(RemainingAllocation::remainingQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (receivedBaseQuantity.compareTo(remainingTotal) > 0) {
            throw new BusinessException("TRANSFER_RECEIVE_EXCESS", HttpStatus.CONFLICT);
        }
        List<ReceiveChunk> result = new ArrayList<>();
        BigDecimal remaining = receivedBaseQuantity;
        for (RemainingAllocation allocation : allocations) {
            if (remaining.signum() == 0) break;
            if (allocation.remainingQuantity() == null
                    || allocation.remainingQuantity().signum() <= 0) continue;
            BigDecimal take = remaining.min(allocation.remainingQuantity());
            result.add(new ReceiveChunk(allocation.allocationId(), take));
            remaining = remaining.subtract(take);
        }
        return result;
    }
}
