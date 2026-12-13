package com.posadvance.platform.order.api.dto.calculation;

import com.posadvance.platform.accounting.api.tax.TaxCalculationMethod;
import com.posadvance.platform.accounting.api.tax.TaxCalculationStatus;
import com.posadvance.platform.accounting.api.tax.TaxRateBreakdownDto;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Full financial calculation result for an Order checkout session.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OrderCheckoutCalculationResult {

    private String merchantId;
    private String storeId;
    private String customerId;

    // --- Subtotals and Discounts ---
    private BigDecimal totalSubtotal;
    private BigDecimal totalCatalogPromotionDiscount;
    private BigDecimal totalOrderDiscount;
    private BigDecimal totalNetLineAmount;

    // --- Statutory Tax Totals ---
    private BigDecimal totalTaxableBase;
    private BigDecimal totalVatAmount;
    private BigDecimal totalNonTaxableAmount;
    private BigDecimal totalOutsideScopeAmount;
    private BigDecimal totalPayableAmount;
    private BigDecimal roundingDifference;

    // --- Tax Metadata ---
    private String taxQuoteId;
    private TaxCalculationStatus taxCalculationStatus;
    private String taxPolicyVersion;
    private String taxpayerProfileVersion;
    private TaxCalculationMethod taxCalculationMethod;
    private Instant quoteAt;
    private Instant taxPointAt;

    // --- Line Breakdown and Tax Slices ---
    private List<CheckoutLineItemResult> lines;
    private List<TaxRateBreakdownDto> taxBreakdowns;
    private String auditEvidence;
}

