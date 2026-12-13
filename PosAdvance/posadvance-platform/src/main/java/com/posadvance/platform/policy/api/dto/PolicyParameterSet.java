package com.posadvance.platform.policy.api.dto;

import java.util.*;

/** Immutable typed rows. This is not lifecycle eligibility, authorization, or a LIVE origin proof. */
public record PolicyParameterSet(UUID policyId, UUID versionId, String ruleTypeCode, int schemaVersion,
        String contentHash, String registryCompatibilityRevision, List<ResolvedPolicyParameter> parameters) {
    public PolicyParameterSet {
        Objects.requireNonNull(policyId); Objects.requireNonNull(versionId); Objects.requireNonNull(ruleTypeCode);
        Objects.requireNonNull(contentHash); Objects.requireNonNull(registryCompatibilityRevision);
        if (schemaVersion < 1) throw new IllegalArgumentException("INVALID_PARAMETER_SCHEMA");
        parameters = parameters.stream().sorted(Comparator.comparing(ResolvedPolicyParameter::parameterKey)).toList();
        Set<String> keys = new HashSet<>();
        for (var p : parameters) if (!keys.add(p.parameterKey())) throw new IllegalArgumentException("DUPLICATE_PARAMETER_KEY");
    }
}
