package com.posadvance.platform.order.internal.service.discount;

import com.posadvance.platform.accounting.api.tax.TaxCategory;
import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;

/**
 * Result of discount allocation for an individual line item.
 */
@Getter
@Builder
public class AllocatedLineDiscount {

    private final String lineId;
    private final String merchantProductId;
    private final BigDecimal lineAmountBeforeDiscount;
    private final BigDecimal allocatedDiscount;
    private final BigDecimal lineAmountAfterDiscount;
    private final TaxCategory taxCategory;
    private final boolean discountEligible;
    private final BigDecimal remainderAbsorbed;
}
