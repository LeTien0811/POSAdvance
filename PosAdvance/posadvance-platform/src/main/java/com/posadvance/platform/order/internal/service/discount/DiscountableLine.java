package com.posadvance.platform.order.internal.service.discount;

import com.posadvance.platform.accounting.api.tax.TaxCategory;

import java.math.BigDecimal;

/**
 * Interface representing a line item eligible for order-level discount
 * allocation.
 */
public interface DiscountableLine {

    String getLineId();

    String getMerchantProductId();

    BigDecimal getQuantity();

    BigDecimal getLineAmountBeforeOrderDiscount();

    boolean isDiscountEligible();

    default TaxCategory getTaxCategory() {
        return TaxCategory.STANDARD;
    }
}
