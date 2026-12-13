package com.posadvance.platform.accounting.api.tax;

import jakarta.validation.constraints.*;
import java.time.Instant;

/** Merchant, version, approval and actor identity are exclusively server-owned. */
public record TaxProfileDraftRequest(
        @NotBlank @Size(max=64) String taxpayerId,
        @NotBlank @Size(max=50) String taxCode,
        @NotBlank @Size(max=255) String legalName,
        @NotNull TaxpayerType taxpayerType,
        @NotNull TaxCalculationMethod calculationMethod,
        DirectTaxBasis directTaxBasis,
        @NotNull Boolean vatRegistered,
        @NotNull RoundingPolicy roundingPolicy,
        @NotNull VatPricePolicy defaultVatPricePolicy,
        @NotNull Instant effectiveFrom,
        Instant effectiveTo,
        @NotBlank @Size(max=1000) String changeReason) { }
