package com.posadvance.platform.accounting.api.tax;

import java.time.Instant;

public record TaxProfileVersionResponse(String versionId, String merchantId, String taxpayerId,
        String taxCode, String legalName, TaxpayerType taxpayerType, TaxCalculationMethod calculationMethod,
        DirectTaxBasis directTaxBasis, Boolean vatRegistered, RoundingPolicy roundingPolicy,
        VatPricePolicy defaultVatPricePolicy, Instant effectiveFrom, Instant effectiveTo,
        TaxProfileApprovalStatus approvalStatus, String supersedesVersionId, Instant createdAt,
        TaxFilingPeriod filingPeriod) {
    /**
     * Resolved read view only: original revision status/content remains unchanged in history.
     * TAX-UNLOCK-1: không ép APPROVED nữa — giữ trạng thái thật (CONFIGURED/APPROVED cũ).
     */
    public TaxProfileVersionResponse effectiveView(Instant from,Instant to) {
        return new TaxProfileVersionResponse(versionId,merchantId,taxpayerId,taxCode,legalName,taxpayerType,
                calculationMethod,directTaxBasis,vatRegistered,roundingPolicy,defaultVatPricePolicy,
                from,to,approvalStatus,supersedesVersionId,createdAt,filingPeriod);
    }
}
