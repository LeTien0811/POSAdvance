package com.posadvance.platform.accounting.api.tax;

import java.math.BigDecimal;
import java.time.Instant;

/** Bill gross is independent of the seller's VAT liability on the turnover. */
public record DirectTurnoverEvidence(String activityCode, String ruleVersionId, String taxpayerProfileVersion,
        BigDecimal rate, BigDecimal turnoverBase, BigDecimal sellerVatAmount, String legalReference,
        Instant effectiveFrom, Instant effectiveTo, Integer roundingScale, String roundingMode) { }
