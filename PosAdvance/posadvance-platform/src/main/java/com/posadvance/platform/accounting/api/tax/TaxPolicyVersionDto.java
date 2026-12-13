package com.posadvance.platform.accounting.api.tax;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * Versioned tax policy representing a specific legislative baseline
 * (e.g., Vietnam VAT 2026.1 baseline effective 01/07/2026 under Law 48/2024/QH15).
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TaxPolicyVersionDto {

    private String policyVersionId;
    private String policyCode;
    private String policyVersion;
    private Instant effectiveFrom;
    private Instant effectiveTo;
    private String legalBaseline;
    private String baselineDate; // e.g. "2026-07-01"
    private String approvedBy;
    private String status; // DRAFT, ACTIVE, DEPRECATED, ARCHIVED
}
