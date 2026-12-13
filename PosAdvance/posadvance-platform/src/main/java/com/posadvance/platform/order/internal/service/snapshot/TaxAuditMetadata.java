package com.posadvance.platform.order.internal.service.snapshot;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * Structured audit and compliance metadata stored inside the immutable Order Tax Snapshot.
 * Eliminates unformatted free-form audit trail strings.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TaxAuditMetadata {
    private String evaluator;
    private String policyVersion;
    private String profileVersion;
    private String calculationMethod;
    private String roundingPolicyVersion;
    private Instant quoteAt;
    private Instant taxPointAt;
    private int rulesAppliedCount;
    private String legalNotice;
}

