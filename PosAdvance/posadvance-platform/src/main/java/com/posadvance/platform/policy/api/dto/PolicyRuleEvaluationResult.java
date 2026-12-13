package com.posadvance.platform.policy.api.dto;

import com.posadvance.platform.policy.api.enums.PolicyEvaluationDecision;
import java.util.List;

public record PolicyRuleEvaluationResult(String ruleTypeCode, PolicyEvaluationDecision decision,
        List<PolicyAtomicEvaluationResult> policies, List<PolicyEvaluationViolation> violations) {
    public PolicyRuleEvaluationResult {
        policies = List.copyOf(policies);
        violations = List.copyOf(violations);
    }
}
