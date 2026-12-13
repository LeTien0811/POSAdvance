package com.posadvance.platform.policy.api.dto;

import com.posadvance.platform.policy.api.enums.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Each snapshot remains one original Definition/Version, never a merged synthetic version. */
public record ResolvedPolicySnapshot(
        UUID policyId, String policyCode, String ruleTypeCode,
        UUID versionId, int versionNo, long versionRevision,
        int parameterSchemaVersion, String formulaCode, Integer formulaVersion,
        PolicyKind policyKind, PolicyMergeStrategy mergeStrategy,
        PolicyOwnerScope ownerScope, boolean mandatory, boolean required,
        String compositionSemantics, String contentHash,
        UUID merchantId, UUID storeId, String domainOperation, String currency, String unit,
        Instant effectiveAt, Instant versionEffectiveFrom, Instant versionEffectiveTo,
        List<ResolvedPolicyParameter> parameters,
        PolicyResolutionLineage assignmentLineage, List<String> resolutionReasons) {
    public ResolvedPolicySnapshot {
        parameters = List.copyOf(parameters);
        resolutionReasons = List.copyOf(resolutionReasons);
    }
}
