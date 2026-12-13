package com.posadvance.platform.order.internal.service.discount;

import com.posadvance.platform.catalog.api.dto.OrderPromotionContracts.*;
import com.posadvance.platform.catalog.api.price.OrderPromotionCalculationApi;
import com.posadvance.platform.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import java.math.BigDecimal;
import java.util.*;

/** Not wired into checkout. Reuse the existing Order allocator, verify its result before returning. */
@Service
@RequiredArgsConstructor
public class OrderPromotionAllocationAdapter {
    private final OrderPromotionCalculationApi promotions;
    private final OrderDiscountAllocationService allocator;

    public Result calculate(Context context, List<Line> lines, List<Rule> verifiedRules, BigDecimal manualDiscount) {
        if (manualDiscount != null && manualDiscount.signum() != 0) throw conflict("ORDER_PROMOTION_MANUAL_DISCOUNT_CONFLICT");
        Selection selected = promotions.select(context, lines, verifiedRules).orElse(null);
        BigDecimal before = lines.stream().map(Line::amountAfterItemPromotion).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (selected == null) return new Result(null, before, BigDecimal.ZERO, before,
                lines.stream().map(l -> new Allocation(l.lineId(), l.amountAfterItemPromotion(), BigDecimal.ZERO, l.amountAfterItemPromotion())).toList());
        List<DiscountableLine> inputs = lines.stream().map(l -> (DiscountableLine) new DiscountableLine() {
            public String getLineId() { return l.lineId(); }
            public String getMerchantProductId() { return l.merchantProductId(); }
            public BigDecimal getQuantity() { return l.quantity(); }
            public BigDecimal getLineAmountBeforeOrderDiscount() { return l.amountAfterItemPromotion(); }
            public boolean isDiscountEligible() { return selected.eligibleLineIds().contains(l.lineId()); }
        }).toList();
        // Existing allocator uses integer VND. Fractional line capacities require an agreed rounding contract.
        if (inputs.stream().anyMatch(l -> l.isDiscountEligible() && l.getLineAmountBeforeOrderDiscount().stripTrailingZeros().scale() > 0))
            throw conflict("ORDER_PROMOTION_FRACTIONAL_VND_UNSUPPORTED");
        DiscountAllocationResult raw = allocator.allocate(selected.discount(), inputs);
        if (raw == null || raw.getAllocatedLines() == null || raw.getTotalAllocatedDiscount() == null
                || raw.getTotalAllocatedDiscount().compareTo(selected.discount()) != 0) throw conflict("ORDER_PROMOTION_ALLOCATION_MISMATCH");
        Map<String, AllocatedLineDiscount> byId = new HashMap<>();
        for (AllocatedLineDiscount a : raw.getAllocatedLines()) {
            if (a == null || byId.putIfAbsent(a.getLineId(), a) != null) throw conflict("ORDER_PROMOTION_ALLOCATION_MISMATCH");
        }
        if (byId.size() != lines.size()) throw conflict("ORDER_PROMOTION_ALLOCATION_MISMATCH");
        List<Allocation> output = new ArrayList<>();
        BigDecimal sum = BigDecimal.ZERO;
        for (Line line : lines) {
            AllocatedLineDiscount a = byId.get(line.lineId());
            BigDecimal amount = line.amountAfterItemPromotion();
            if (a == null || a.getAllocatedDiscount() == null || a.getAllocatedDiscount().signum() < 0
                    || a.getAllocatedDiscount().compareTo(amount) > 0 || (!selected.eligibleLineIds().contains(line.lineId()) && a.getAllocatedDiscount().signum() != 0)
                    || !Objects.equals(line.merchantProductId(), a.getMerchantProductId())) throw conflict("ORDER_PROMOTION_ALLOCATION_MISMATCH");
            sum = sum.add(a.getAllocatedDiscount());
            output.add(new Allocation(line.lineId(), amount, a.getAllocatedDiscount(), amount.subtract(a.getAllocatedDiscount())));
        }
        if (sum.compareTo(selected.discount()) != 0) throw conflict("ORDER_PROMOTION_ALLOCATION_MISMATCH");
        return new Result(selected, before, sum, before.subtract(sum), output);
    }
    private static BusinessException conflict(String code) { return new BusinessException(code, HttpStatus.CONFLICT); }
}
