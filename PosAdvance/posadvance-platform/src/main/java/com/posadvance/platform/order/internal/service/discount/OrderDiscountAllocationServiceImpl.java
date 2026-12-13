package com.posadvance.platform.order.internal.service.discount;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

@Slf4j
@Service
public class OrderDiscountAllocationServiceImpl implements OrderDiscountAllocationService {

    private static final int SCALE = 0; // Standard integer scale for VND currency
    private static final RoundingMode ROUNDING_MODE = RoundingMode.HALF_UP;

    @Override
    public DiscountAllocationResult allocate(BigDecimal orderDiscount, List<? extends DiscountableLine> lines) {
        if (orderDiscount != null && orderDiscount.compareTo(BigDecimal.ZERO) < 0) {
            log.error("Rejected negative order discount: {}", orderDiscount);
            throw new DiscountAllocationException("DISCOUNT_MUST_BE_NON_NEGATIVE",
                    "Order discount must be non-negative: " + orderDiscount);
        }

        if (lines == null || lines.isEmpty()) {
            return DiscountAllocationResult.builder()
                    .requestedOrderDiscount(orderDiscount != null ? orderDiscount : BigDecimal.ZERO)
                    .totalAllocatedDiscount(BigDecimal.ZERO)
                    .totalEligibleAmount(BigDecimal.ZERO)
                    .roundingAdjustment(BigDecimal.ZERO)
                    .allocatedLines(Collections.emptyList())
                    .build();
        }

        BigDecimal requestedDiscount = (orderDiscount != null && orderDiscount.compareTo(BigDecimal.ZERO) > 0)
                ? orderDiscount.setScale(SCALE, ROUNDING_MODE)
                : BigDecimal.ZERO;

        // 1. Filter and calculate eligible total
        BigDecimal totalEligibleAmount = BigDecimal.ZERO;
        List<DiscountableLine> eligibleLines = new ArrayList<>();

        for (DiscountableLine line : lines) {
            BigDecimal lineAmount = line.getLineAmountBeforeOrderDiscount() != null
                    ? line.getLineAmountBeforeOrderDiscount()
                    : BigDecimal.ZERO;

            if (line.isDiscountEligible() && lineAmount.compareTo(BigDecimal.ZERO) > 0) {
                eligibleLines.add(line);
                totalEligibleAmount = totalEligibleAmount.add(lineAmount);
            }
        }

        // Edge case: No eligible lines or eligible sum is zero
        if (eligibleLines.isEmpty() || totalEligibleAmount.compareTo(BigDecimal.ZERO) == 0) {
            if (requestedDiscount.compareTo(BigDecimal.ZERO) > 0) {
                log.error("Requested discount {} but no eligible items found", requestedDiscount);
                throw new DiscountAllocationException("DISCOUNT_EXCEEDS_ELIGIBLE_AMOUNT",
                        "Requested discount (" + requestedDiscount + " VND) exceeds total eligible line amount (0 VND).");
            }

            List<AllocatedLineDiscount> allocated = lines.stream()
                    .map(l -> AllocatedLineDiscount.builder()
                            .lineId(l.getLineId())
                            .merchantProductId(l.getMerchantProductId())
                            .lineAmountBeforeDiscount(l.getLineAmountBeforeOrderDiscount() != null ? l.getLineAmountBeforeOrderDiscount() : BigDecimal.ZERO)
                            .allocatedDiscount(BigDecimal.ZERO)
                            .lineAmountAfterDiscount(l.getLineAmountBeforeOrderDiscount() != null ? l.getLineAmountBeforeOrderDiscount() : BigDecimal.ZERO)
                            .taxCategory(l.getTaxCategory())
                            .discountEligible(l.isDiscountEligible())
                            .remainderAbsorbed(BigDecimal.ZERO)
                            .build())
                    .toList();

            return DiscountAllocationResult.builder()
                    .requestedOrderDiscount(requestedDiscount)
                    .totalAllocatedDiscount(BigDecimal.ZERO)
                    .totalEligibleAmount(totalEligibleAmount)
                    .roundingAdjustment(BigDecimal.ZERO)
                    .allocatedLines(allocated)
                    .build();
        }

        // Strict rule: Refuse silent capping when discount exceeds eligible amount
        if (requestedDiscount.compareTo(totalEligibleAmount) > 0) {
            log.error("Order discount {} exceeds total eligible amount {}", requestedDiscount, totalEligibleAmount);
            throw new DiscountAllocationException("DISCOUNT_EXCEEDS_ELIGIBLE_AMOUNT",
                    "Requested discount (" + requestedDiscount + " VND) exceeds total eligible line amount (" +
                            totalEligibleAmount + " VND). Automatic capping without explicit campaign capping policy is prohibited.");
        }

        BigDecimal effectiveDiscount = requestedDiscount;

        // 2. Initial Proportional Allocation
        Map<String, BigDecimal> lineAllocations = new LinkedHashMap<>();
        Map<String, BigDecimal> lineRemainders = new LinkedHashMap<>();
        BigDecimal sumAllocated = BigDecimal.ZERO;

        for (DiscountableLine line : eligibleLines) {
            BigDecimal lineAmount = line.getLineAmountBeforeOrderDiscount();
            // lineShare = effectiveDiscount * (lineAmount / totalEligibleAmount)
            BigDecimal rawShare = effectiveDiscount.multiply(lineAmount)
                    .divide(totalEligibleAmount, 8, RoundingMode.HALF_UP);
            BigDecimal roundedShare = rawShare.setScale(SCALE, ROUNDING_MODE);

            lineAllocations.put(line.getLineId(), roundedShare);
            lineRemainders.put(line.getLineId(), BigDecimal.ZERO);
            sumAllocated = sumAllocated.add(roundedShare);
        }

        // 3. Remainder Reconciliation & Deterministic Tie-breaking
        BigDecimal remainder = effectiveDiscount.subtract(sumAllocated);

        if (remainder.compareTo(BigDecimal.ZERO) != 0) {
            // Sort eligible lines deterministically:
            // 1. Amount DESC
            // 2. LineId ASC (Tie-breaker for identical amounts)
            List<DiscountableLine> sorted = new ArrayList<>(eligibleLines);
            sorted.sort((a, b) -> {
                int cmp = b.getLineAmountBeforeOrderDiscount().compareTo(a.getLineAmountBeforeOrderDiscount());
                if (cmp != 0) {
                    return cmp;
                }
                return a.getLineId().compareTo(b.getLineId());
            });

            long unitsToDistribute = remainder.abs().longValueExact();
            BigDecimal step = remainder.compareTo(BigDecimal.ZERO) > 0 ? BigDecimal.ONE : BigDecimal.ONE.negate();

            int sortedIdx = 0;
            while (unitsToDistribute > 0 && !sorted.isEmpty()) {
                DiscountableLine targetLine = sorted.get(sortedIdx % sorted.size());
                String id = targetLine.getLineId();

                BigDecimal currentAlloc = lineAllocations.get(id);
                BigDecimal newAlloc = currentAlloc.add(step);

                // Boundary check: 0 <= newAlloc <= lineAmount
                if (newAlloc.compareTo(BigDecimal.ZERO) >= 0 &&
                        newAlloc.compareTo(targetLine.getLineAmountBeforeOrderDiscount()) <= 0) {
                    lineAllocations.put(id, newAlloc);
                    lineRemainders.put(id, lineRemainders.get(id).add(step));
                    unitsToDistribute--;
                }

                sortedIdx++;
                if (sortedIdx > sorted.size() * 10) {
                    // Safety break in case lines are completely saturated
                    break;
                }
            }
        }

        // 4. Assemble Final Result
        BigDecimal totalAllocated = BigDecimal.ZERO;
        List<AllocatedLineDiscount> resultLines = new ArrayList<>();

        for (DiscountableLine line : lines) {
            BigDecimal beforeAmount = line.getLineAmountBeforeOrderDiscount() != null
                    ? line.getLineAmountBeforeOrderDiscount()
                    : BigDecimal.ZERO;
            BigDecimal lineDiscount = lineAllocations.getOrDefault(line.getLineId(), BigDecimal.ZERO);
            BigDecimal absorbed = lineRemainders.getOrDefault(line.getLineId(), BigDecimal.ZERO);
            BigDecimal afterAmount = beforeAmount.subtract(lineDiscount);

            resultLines.add(AllocatedLineDiscount.builder()
                    .lineId(line.getLineId())
                    .merchantProductId(line.getMerchantProductId())
                    .lineAmountBeforeDiscount(beforeAmount)
                    .allocatedDiscount(lineDiscount)
                    .lineAmountAfterDiscount(afterAmount)
                    .taxCategory(line.getTaxCategory())
                    .discountEligible(line.isDiscountEligible())
                    .remainderAbsorbed(absorbed)
                    .build());

            totalAllocated = totalAllocated.add(lineDiscount);
        }

        return DiscountAllocationResult.builder()
                .requestedOrderDiscount(requestedDiscount)
                .totalAllocatedDiscount(totalAllocated)
                .totalEligibleAmount(totalEligibleAmount)
                .roundingAdjustment(remainder)
                .allocatedLines(resultLines)
                .build();
    }
}
