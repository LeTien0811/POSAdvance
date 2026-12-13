package com.posadvance.platform.policy.api.dto;

import com.posadvance.platform.policy.api.enums.PolicyResolutionStatus;
import java.time.Instant;
import java.util.List;

/** UNRESOLVED exposes no consumable snapshots; consumers must fail closed. */
public record PolicyResolutionResponse(
        PolicyResolutionStatus resolutionStatus, List<ResolvedPolicySnapshot> resolvedPolicies,
        List<PolicyResolutionDiagnostic> diagnostics, List<PolicyResolutionLineage> lineage, Instant resolvedAt,
        String originProof) {
    /** Legacy construction is preserved, but an unsigned response cannot authorize PM-04 evaluation. */
    public PolicyResolutionResponse(PolicyResolutionStatus status, List<ResolvedPolicySnapshot> policies,
            List<PolicyResolutionDiagnostic> diagnostics, List<PolicyResolutionLineage> lineage, Instant resolvedAt) {
        this(status, policies, diagnostics, lineage, resolvedAt, null);
    }
    public PolicyResolutionResponse {
        resolvedPolicies = List.copyOf(resolvedPolicies);
        diagnostics = List.copyOf(diagnostics);
        lineage = List.copyOf(lineage);
    }
}
