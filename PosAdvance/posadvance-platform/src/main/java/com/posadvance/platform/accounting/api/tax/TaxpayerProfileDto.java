package com.posadvance.platform.accounting.api.tax;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * Taxpayer profile representing a merchant's legal tax setup.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TaxpayerProfileDto {

    private String merchantId;
    private String taxpayerId;
    private String taxCode;
    private String profileVersion;
    private TaxCalculationMethod calculationMethod;
    private Boolean vatRegistered;
    private RoundingPolicy defaultRoundingPolicy;
    private Instant effectiveFrom;
    private Instant effectiveTo;
    private String status;
}
