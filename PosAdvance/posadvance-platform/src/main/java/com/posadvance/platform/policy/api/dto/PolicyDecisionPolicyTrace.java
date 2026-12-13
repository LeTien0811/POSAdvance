package com.posadvance.platform.policy.api.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record PolicyDecisionPolicyTrace(UUID policyId, UUID versionId, int versionNo, String versionKind,
        String formulaCode, Integer formulaVersion, int parameterSchemaVersion, String contentHash,
        boolean mandatory, Instant effectiveAt, PolicyResolutionLineage assignmentLineage, List<String> resolutionReasons) {
    public PolicyDecisionPolicyTrace { resolutionReasons = List.copyOf(resolutionReasons); }
}
