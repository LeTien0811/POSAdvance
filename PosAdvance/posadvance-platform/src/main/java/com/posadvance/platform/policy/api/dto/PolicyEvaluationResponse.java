package com.posadvance.platform.policy.api.dto;

import com.posadvance.platform.policy.api.enums.PolicyEvaluationDecision;
import java.time.Instant;
import java.util.List;

/** No total calculated money is inferred from multiple atomic formula outputs. */
public record PolicyEvaluationResponse(PolicyEvaluationDecision decision, List<PolicyRuleEvaluationResult> ruleResults,
        List<PolicyEvaluationViolation> violations, String evidenceHash, Instant evaluationTimestamp,
        List<PolicyResolutionLineage> resolutionLineage, String verifiedFactsHash) {
    public PolicyEvaluationResponse(PolicyEvaluationDecision decision, List<PolicyRuleEvaluationResult> ruleResults,
            List<PolicyEvaluationViolation> violations, String evidenceHash, Instant timestamp, List<PolicyResolutionLineage> lineage) {
        this(decision, ruleResults, violations, evidenceHash, timestamp, lineage, null);
    }
    public PolicyEvaluationResponse {
        ruleResults = List.copyOf(ruleResults);
        violations = List.copyOf(violations);
        resolutionLineage = List.copyOf(resolutionLineage);
    }
}
