package com.posadvance.platform.accounting.api.tax;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Result returned by Accounting Tax Core for a TaxQuoteRequest.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TaxQuoteResult {

    private String quoteId;
    private String merchantId;
    private String storeId;
    private String taxpayerProfileVersion;
    private String policyVersion;
    private TaxCalculationMethod calculationMethod;
    private TaxCalculationStatus calculationStatus;
    private RoundingPolicy roundingPolicy;

    /**
     * Total taxable base for VAT (Only TAXABLE_RATE and ZERO_RATE lines).
     * Strictly EXCLUDES NON_TAXABLE and OUT_OF_SCOPE items.
     */
    private BigDecimal totalTaxableBase;

    /**
     * Total calculated VAT amount.
     */
    private BigDecimal totalVatAmount;

    /**
     * Total non-taxable amount (NON_TAXABLE lines under Article 5 Law 48/2024/QH15).
     */
    private BigDecimal totalNonTaxableAmount;

    /**
     * Total outside-scope amount (OUT_OF_SCOPE lines not subject to VAT declaration).
     */
    private BigDecimal totalOutsideScopeAmount;

    /**
     * Total payable amount: totalTaxableBase + totalVatAmount + totalNonTaxableAmount + totalOutsideScopeAmount
     * (or sum of line payables). Preserves historical total for legacy orders.
     */
    private BigDecimal totalPayableAmount;

    /**
     * Remainder or rounding adjustment difference during group/document reconciliation.
     */
    private BigDecimal roundingDifference;

    private List<TaxQuoteLineResult> lines;
    private List<TaxRateBreakdownDto> taxBreakdowns;
    private Instant quoteAt;
    private Instant taxPointAt;
    private Instant evaluatedAt;
    private String roundingEvidence;
}
