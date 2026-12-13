package com.posadvance.platform.policy.api.dto;

import com.posadvance.platform.policy.api.enums.PolicyEvaluationDecision;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record PolicyAtomicEvaluationResult(
        UUID policyId, UUID policyVersionId, String ruleTypeCode, int parameterSchemaVersion,
        String formulaCode, Integer formulaVersion, String contentHash, boolean mandatory, boolean required,
        PolicyEvaluationDecision decision,
        Map<String, BigDecimal> calculatedValues, List<PolicyEvaluationViolation> violations,
        PolicyResolutionLineage resolutionLineage) {
    public PolicyAtomicEvaluationResult {
        calculatedValues = Map.copyOf(calculatedValues);
        violations = List.copyOf(violations);
    }
}
