package com.posadvance.platform.order.api.dto.calculation;

import com.posadvance.platform.accounting.api.tax.TaxCategory;
import com.posadvance.platform.catalog.api.enums.PriceSource;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.List;

/**
 * Line item financial breakdown resulting from real checkout calculation.
 * Preserves complete audit trail from Catalog, Pricing, Promotion, and Tax Core.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CheckoutLineItemResult {

    private String lineId;
    private String merchantProductId;
    private String productName;
    private String sku;
    private String baseUnit;
    private BigDecimal quantity;

    // --- Pricing Engine Output ---
    private BigDecimal baseUnitPrice;
    private PriceSource priceSource;
    private Long priceVersion;
    private String sourcePriceId;

    // --- Promotion Output ---
    private String promotionName;
    private BigDecimal unitPriceAfterDiscount;
    private BigDecimal lineSubtotal;
    private BigDecimal linePromotionDiscount;
    private BigDecimal lineAmountBeforeOrderDiscount;

    // --- Order-Level Discount Allocation ---
    private Boolean discountEligible;
    private BigDecimal allocatedOrderDiscount;
    private BigDecimal netLineAmount;

    // --- Accounting Tax Core Output ---
    private TaxCategory taxCategory;
    private String taxRateCode;
    private BigDecimal vatRate;
    private BigDecimal taxableBase;
    private BigDecimal vatAmount;
    private BigDecimal nonTaxableAmount;
    private BigDecimal outsideScopeAmount;
    private Boolean isTaxInclusive;
    private BigDecimal linePayable;
    private String taxRuleId;
    private String taxRuleVersion;
    private String legalReference;
    private List<String> legalProvisionRefs;
    private String roundingEvidence;
}

