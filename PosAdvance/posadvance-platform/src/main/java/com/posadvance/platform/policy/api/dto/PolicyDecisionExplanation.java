package com.posadvance.platform.policy.api.dto;

import com.posadvance.platform.policy.api.enums.PolicyEvaluationDecision;
import java.time.Instant;
import java.util.List;

public record PolicyDecisionExplanation(String availability, List<String> diagnosticCodes,
        PolicyDecisionEvidenceReference reference, PolicyEvaluationDecision evaluationDecision,
        String evidenceHash, String verifiedFactsHash, Instant evaluationTimestamp,
        List<PolicyRuleEvaluationResult> ruleResults, List<PolicyDecisionPolicyTrace> policies,
        boolean numericDetailsRedacted, String businessApplicationStatus) {
    public PolicyDecisionExplanation {
        diagnosticCodes = List.copyOf(diagnosticCodes);
        ruleResults = List.copyOf(ruleResults);
        policies = List.copyOf(policies);
    }
}
