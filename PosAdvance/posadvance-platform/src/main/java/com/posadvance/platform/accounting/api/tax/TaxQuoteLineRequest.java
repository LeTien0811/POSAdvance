package com.posadvance.platform.accounting.api.tax;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * Line item input for tax quote calculation.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TaxQuoteLineRequest {

    private String lineId;
    private String merchantProductId;
    private BigDecimal quantity;
    private BigDecimal unitPrice;

    /**
     * Line amount after applying line-level promotions and allocated order discounts.
     */
    private BigDecimal lineAmount;
    private BigDecimal lineAmountBeforeDiscount;
    private BigDecimal allocatedDiscount;
    private TaxCategory taxCategory;
    private Boolean isTaxInclusive;
    private Boolean discountEligible;
}
