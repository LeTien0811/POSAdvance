package com.posadvance.platform.accounting.internal.tax.dto;

import com.posadvance.platform.accounting.api.tax.*;

/** HTTP-only representation. Never use it for decision contentHash/canonical evidence. */
public record TaxProfileHttpResponse(String versionId,String merchantId,String taxpayerId,String taxCode,String legalName,
        TaxpayerType taxpayerType,TaxCalculationMethod calculationMethod,DirectTaxBasis directTaxBasis,Boolean vatRegistered,
        RoundingPolicy roundingPolicy,VatPricePolicy defaultVatPricePolicy,String effectiveFrom,String effectiveTo,
        TaxProfileApprovalStatus approvalStatus,String supersedesVersionId,String createdAt,TaxFilingPeriod filingPeriod) {
    public static TaxProfileHttpResponse from(TaxProfileVersionResponse v) {
        return new TaxProfileHttpResponse(v.versionId(),v.merchantId(),v.taxpayerId(),v.taxCode(),v.legalName(),v.taxpayerType(),v.calculationMethod(),v.directTaxBasis(),v.vatRegistered(),v.roundingPolicy(),v.defaultVatPricePolicy(),v.effectiveFrom()==null?null:v.effectiveFrom().toString(),v.effectiveTo()==null?null:v.effectiveTo().toString(),v.approvalStatus(),v.supersedesVersionId(),v.createdAt()==null?null:v.createdAt().toString(),v.filingPeriod());
    }
}
