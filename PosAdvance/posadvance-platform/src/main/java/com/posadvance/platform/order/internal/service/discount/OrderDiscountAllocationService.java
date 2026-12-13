package com.posadvance.platform.order.internal.service.discount;

import java.math.BigDecimal;
import java.util.List;

/**
 * Pure, database-independent calculation service for allocating order-level discounts
 * proportionally and deterministically across eligible line items.
 */
public interface OrderDiscountAllocationService {

    /**
     * Allocate an order-level discount across order lines.
     *
     * @param orderDiscount Total order-level discount amount to distribute (VND)
     * @param lines         List of line items
     * @return DiscountAllocationResult containing line-by-line allocated amounts and conservation audit
     */
    DiscountAllocationResult allocate(BigDecimal orderDiscount, List<? extends DiscountableLine> lines);
}

