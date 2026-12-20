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
 * Request payload sent by Order Service to Accounting Tax Core to request a VAT tax quote.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TaxQuoteRequest {

    private String merchantId;
    private String storeId;
    /** Explicit internal frozen-POS contract, not a request for generic legacy quoting. */
    private boolean directTurnoverPos;
    private String currencyCode;
    private Instant quoteTimestamp;
    private Instant taxPointAt;
    private TaxCalculationMethod calculationMethod;
    private String policyVersion;
    private RoundingPolicy roundingPolicy;
    private BigDecimal orderLevelDiscountAmount;
    private List<TaxQuoteLineRequest> lines;

    /**
     * Set to true if evaluating a legacy historical order without classified tax metadata.
     */
    private Boolean isLegacyOrder;

    /**
     * Preserved historical total amount of legacy order.
     */
    private BigDecimal historicalTotalAmount;
}
