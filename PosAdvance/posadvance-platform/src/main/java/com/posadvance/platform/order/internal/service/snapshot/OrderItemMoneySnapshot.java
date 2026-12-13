package com.posadvance.platform.order.internal.service.snapshot;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

/**
 * Line item financial and tax snapshot stored inside OrderTaxSnapshot.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OrderItemMoneySnapshot {
    private String lineId;
    private String merchantProductId;
    private String variantId;
    private String sku;
    private String productName;
    private BigDecimal quantity;
    private BigDecimal unitPrice;
    private BigDecimal lineGross;
    private BigDecimal allocatedDiscount;
    private String taxCategory;
    private String taxRateCode;
    private BigDecimal vatRate;
    private BigDecimal taxableBase;
    private BigDecimal vatAmount;
    private BigDecimal nonTaxableAmount;
    private BigDecimal outsideScopeAmount;
    private Boolean isTaxInclusive;
    private BigDecimal linePayable;
    private String ruleId;
    private String ruleVersion;
    private String legalReference;
    private List<String> legalProvisionRefs;
    private String roundingEvidence;
}

