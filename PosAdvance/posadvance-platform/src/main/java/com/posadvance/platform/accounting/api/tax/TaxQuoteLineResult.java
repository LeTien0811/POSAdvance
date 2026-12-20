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
 * Calculated tax result for a specific order line item with full audit and legal traceability.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TaxQuoteLineResult {

    private String lineId;
    private String merchantProductId;
    private BigDecimal lineAmount;
    private TaxCategory taxCategory;
    private String taxRateCode;
    private BigDecimal vatRate;
    private BigDecimal taxableBase;
    private BigDecimal vatAmount;
    private BigDecimal nonTaxableAmount;
    private BigDecimal outsideScopeAmount;
    private Boolean isTaxInclusive;
    private BigDecimal linePayable;
    private DirectTurnoverEvidence directTurnover;

    // Audit and Legal Traceability
    private String ruleId;
    private String ruleVersion;
    private String legalReference;
    private List<String> legalProvisionRefs;
    private Instant effectiveFrom;
    private Instant effectiveTo;
    private Instant quoteAt;
    private Instant taxPointAt;
    private String roundingEvidence;
}
