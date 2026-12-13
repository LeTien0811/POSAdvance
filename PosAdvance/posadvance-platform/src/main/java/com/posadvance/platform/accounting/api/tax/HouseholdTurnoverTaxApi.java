package com.posadvance.platform.accounting.api.tax;

/** Separate from credit-VAT quotes and Order snapshot conservation. Never changes Payment amounts. */
public interface HouseholdTurnoverTaxApi {
    HouseholdTurnoverTaxResult calculate(HouseholdTurnoverTaxRequest request);
}
