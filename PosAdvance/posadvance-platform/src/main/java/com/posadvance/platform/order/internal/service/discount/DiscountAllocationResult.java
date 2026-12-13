package com.posadvance.platform.order.internal.service.discount;

import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;
import java.util.List;

/**
 * Result of order-level discount allocation across all order lines.
 */
@Getter
@Builder
public class DiscountAllocationResult {

    private final BigDecimal requestedOrderDiscount;
    private final BigDecimal totalAllocatedDiscount;
    private final BigDecimal totalEligibleAmount;
    private final BigDecimal roundingAdjustment;
    private final List<AllocatedLineDiscount> allocatedLines;
}

