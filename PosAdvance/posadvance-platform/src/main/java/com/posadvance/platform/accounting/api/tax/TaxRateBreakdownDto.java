package com.posadvance.platform.accounting.api.tax;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.List;

/**
 * Breakdown of taxable bases and VAT amounts grouped by tax rate or tax category.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TaxRateBreakdownDto {

    private TaxCategory taxCategory;
    private String taxRateCode;
    private BigDecimal vatRate;
    private BigDecimal taxableBase;
    private BigDecimal vatAmount;
    private BigDecimal nonTaxableAmount;
    private BigDecimal outsideScopeAmount;
    private BigDecimal grossPayable;
    private Integer itemCount;
    private String ruleId;
    private String ruleVersion;
    private String legalReference;
    private List<String> legalProvisionRefs;
}
