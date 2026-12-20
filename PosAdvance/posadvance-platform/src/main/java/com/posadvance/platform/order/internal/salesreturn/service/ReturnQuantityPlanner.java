package com.posadvance.platform.order.internal.salesreturn.service;

import com.posadvance.platform.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Quy doi tra hang theo don vi ban goc sang don vi co so va phan bo lo goc.
 * requestedQty cua API la so luong don vi ban (Lon/Thung); moi so luong ton,
 * lo va COGS deu dung baseQty. Khong suy dien khi snapshot goc thieu.
 */
final class ReturnQuantityPlanner {
    private ReturnQuantityPlanner() {
    }

    record UnitSnapshot(String soldUnitCode, BigDecimal conversionRate, String baseUnitCode) {
    }

    record LotPlan(String lotId, BigDecimal baseQuantity, BigDecimal unitCost) {
    }

    static UnitSnapshot snapshot(String sellingUnit, BigDecimal sellingQuantity,
                                 BigDecimal conversionFactor, String baseUnit,
                                 BigDecimal baseQuantity, BigDecimal quantity) {
        String soldUnit = sellingUnit == null || sellingUnit.isBlank() ? baseUnit : sellingUnit;
        BigDecimal soldQty = sellingQuantity == null ? quantity : sellingQuantity;
        if (soldUnit == null || soldUnit.isBlank() || baseUnit == null || baseUnit.isBlank()
                || soldQty == null || soldQty.signum() <= 0) {
            throw conflict("RETURN_UNIT_SNAPSHOT_MISSING");
        }
        BigDecimal conversion = conversionFactor;
        if (conversion == null && baseQuantity != null && baseQuantity.signum() > 0) {
            conversion = baseQuantity.divide(soldQty, 6, RoundingMode.HALF_UP);
        }
        if (conversion == null && soldUnit.equals(baseUnit)
                && (baseQuantity == null || baseQuantity.compareTo(soldQty) == 0)) {
            conversion = BigDecimal.ONE;
        }
        if (conversion == null || conversion.compareTo(BigDecimal.ONE) < 0
                || conversion.stripTrailingZeros().scale() > 6) {
            throw conflict("RETURN_UNIT_SNAPSHOT_MISSING");
        }
        if (baseQuantity != null
                && baseQuantity(soldQty, conversion).compareTo(baseQuantity.setScale(4, RoundingMode.HALF_UP)) != 0) {
            throw conflict("RETURN_UNIT_SNAPSHOT_INCONSISTENT");
        }
        return new UnitSnapshot(soldUnit, conversion, baseUnit);
    }

    static BigDecimal baseQuantity(BigDecimal soldQuantity, BigDecimal conversionRate) {
        return soldQuantity.multiply(conversionRate).setScale(4, RoundingMode.HALF_UP);
    }

    /**
     * Phan bo returnBaseQty vao cac lo goc theo thu tu allocation goc, tru
     * phan da tra truoc do tung lo. clientLotId neu co thi chi tra vao lo do.
     */
    static List<LotPlan> planLots(BigDecimal returnBaseQty,
                                  List<LotPlan> originalAllocations,
                                  Map<String, BigDecimal> previouslyReturnedByLot,
                                  String clientLotId) {
        if (originalAllocations == null || originalAllocations.isEmpty()) {
            if (clientLotId != null && !clientLotId.isBlank()) {
                throw bad("LOT_NOT_IN_ORIGINAL_SALE");
            }
            return List.of();
        }
        BigDecimal remaining = returnBaseQty;
        List<LotPlan> result = new ArrayList<>();
        for (LotPlan original : originalAllocations) {
            if (remaining.signum() <= 0) break;
            if (clientLotId != null && !clientLotId.isBlank()
                    && !clientLotId.equals(original.lotId())) {
                continue;
            }
            BigDecimal already = previouslyReturnedByLot == null
                    ? BigDecimal.ZERO
                    : previouslyReturnedByLot.getOrDefault(original.lotId(), BigDecimal.ZERO);
            BigDecimal lotRemaining = original.baseQuantity().subtract(already);
            if (lotRemaining.signum() < 0) {
                throw conflict("RETURN_LOT_ALLOCATION_EXCEEDED");
            }
            if (lotRemaining.signum() == 0) continue;
            BigDecimal take = remaining.min(lotRemaining).setScale(4, RoundingMode.HALF_UP);
            if (take.signum() > 0) {
                result.add(new LotPlan(original.lotId(), take, original.unitCost()));
                remaining = remaining.subtract(take);
            }
        }
        if (remaining.signum() > 0) {
            throw bad(clientLotId == null || clientLotId.isBlank()
                    ? "RETURN_EXCEEDS_ORIGINAL_LOT_ALLOCATION"
                    : "LOT_NOT_IN_ORIGINAL_SALE");
        }
        return List.copyOf(result);
    }

    private static BusinessException bad(String code) {
        return new BusinessException(code, HttpStatus.BAD_REQUEST);
    }

    private static BusinessException conflict(String code) {
        return new BusinessException(code, HttpStatus.CONFLICT);
    }
}
