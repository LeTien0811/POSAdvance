package com.posadvance.platform.accounting.api.tax;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** Seller liabilities are disclosures, never additions to the customer payable. */
public record HouseholdTurnoverTaxResult(String merchantId,String storeId,String taxpayerId,
        String taxpayerProfileVersion,Instant taxPointAt,String currencyCode,
        BigDecimal grossTurnover,BigDecimal vatTaxableTurnover,BigDecimal pitTaxableTurnover,
        BigDecimal sellerVatLiability,BigDecimal sellerPersonalIncomeTaxLiability,
        BigDecimal customerPayableAmount,List<HouseholdTurnoverLineResult> activities) {
    public HouseholdTurnoverTaxResult { activities = List.copyOf(activities); }
}
