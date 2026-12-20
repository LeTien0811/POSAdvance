package com.posadvance.platform.accounting.internal.tax.domain;

import com.posadvance.platform.accounting.api.tax.RoundingPolicy;
import com.posadvance.platform.accounting.api.tax.TaxCalculationMethod;
import com.posadvance.platform.accounting.api.tax.TaxpayerType;
import com.posadvance.platform.accounting.api.tax.DirectTaxBasis;
import com.posadvance.platform.accounting.api.tax.VatPricePolicy;
import com.posadvance.platform.accounting.api.tax.TaxFilingPeriod;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * Merchant Taxpayer Profile representing legal tax registration with the tax authority.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TaxpayerProfile {

    private String merchantId;
    private String taxpayerId;
    private String taxIdentificationNumber; // Mã số thuế (MST)
    private String legalName;
    private TaxCalculationMethod calculationMethod; // CREDIT_METHOD or DIRECT_METHOD
    private TaxpayerType taxpayerType;
    private DirectTaxBasis directTaxBasis;
    private VatPricePolicy defaultVatPricePolicy;
    private Boolean vatRegistered;
    private RoundingPolicy defaultRoundingPolicy;
    private String activeProfileVersion;
    private Instant effectiveFrom;
    private Instant effectiveTo;
    private TaxFilingPeriod filingPeriod; // TAX-UNLOCK-1, null ở phiên bản cũ
    private String status; // ACTIVE, SUSPENDED, TERMINATED

    public boolean isEffectiveAt(Instant timestamp) {
        if (timestamp == null || !"ACTIVE".equalsIgnoreCase(status)) {
            return false;
        }
        boolean afterStart = effectiveFrom == null || !timestamp.isBefore(effectiveFrom);
        boolean beforeEnd = effectiveTo == null || timestamp.isBefore(effectiveTo);
        return afterStart && beforeEnd;
    }
}

