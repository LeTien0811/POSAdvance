package com.posadvance.platform.accounting.internal.tax.domain;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.List;

/**
 * Versioned Tax Policy encapsulating the legislative baseline.
 * Baseline Date: 01/07/2026 (Luật Thuế GTGT 48/2024/QH15, NĐ 181/2025/NĐ-CP, TT 69/2025/TT-BTC).
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TaxPolicyVersion {

    private String policyVersionId;
    private String policyCode;        // e.g. "VN-VAT-2026.1"
    private String policyVersion;     // e.g. "1.0.0"
    private Instant effectiveFrom;    // e.g. 2026-07-01T00:00:00Z
    private Instant effectiveTo;      // e.g. 2099-12-31T23:59:59Z
    private String legalBaseline;     // "Luật Thuế GTGT 48/2024/QH15"
    private List<String> statutoryReferences;
    private String approvedBy;
    private Instant approvedAt;
    private String status;            // ACTIVE, ARCHIVED, DRAFT

    public boolean isEffectiveAt(Instant timestamp) {
        if (timestamp == null || !"ACTIVE".equalsIgnoreCase(status)) {
            return false;
        }
        boolean afterStart = effectiveFrom == null || !timestamp.isBefore(effectiveFrom);
        boolean beforeEnd = effectiveTo == null || !timestamp.isAfter(effectiveTo);
        return afterStart && beforeEnd;
    }
}

