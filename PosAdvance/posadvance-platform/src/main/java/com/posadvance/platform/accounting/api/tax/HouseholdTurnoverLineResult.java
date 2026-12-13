package com.posadvance.platform.accounting.api.tax;

import java.math.BigDecimal;

public record HouseholdTurnoverLineResult(String activityCode, BigDecimal grossTurnover,
        BigDecimal vatTaxableTurnover, BigDecimal pitTaxableTurnover,
        BigDecimal sellerVatLiability, BigDecimal sellerPersonalIncomeTaxLiability,
        String vatRuleVersionId, String pitRuleVersionId,
        String vatLegalReference, String pitLegalReference,
        String vatRoundingEvidence, String pitRoundingEvidence) { }
