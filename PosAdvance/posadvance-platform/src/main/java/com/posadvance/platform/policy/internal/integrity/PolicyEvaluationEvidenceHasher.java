package com.posadvance.platform.policy.internal.integrity;

import com.posadvance.platform.policy.api.dto.*;
import com.posadvance.platform.policy.api.enums.PolicyEvaluationDecision;
import org.springframework.stereotype.Component;
import java.util.List;

/** One evidence V1 implementation shared by PM-04 emission and PM-11 inquiry. No re-evaluation. */
@Component
public class PolicyEvaluationEvidenceHasher {
    public String evidenceHash(PolicyEvaluationRequest request, List<String> originalActor,
            PolicyEvaluationDecision decision, List<PolicyRuleEvaluationResult> results, List<PolicyEvaluationViolation> violations) {
        return PolicyEvaluationCanonicalData.hash(List.of("POLICY_EVALUATION_EVIDENCE_V1",
                request.resolutionRequest(), request.resolution().resolutionStatus(), request.resolution().resolvedPolicies(),
                request.resolution().lineage(), request.resolution().diagnostics(), request.evaluationMode(), request.purpose(), request.composition(),
                request.context(), request.factsByRuleType(), originalActor, decision, results, violations));
    }

    public String factsHash(PolicyEvaluationRequest request) {
        return PolicyEvaluationCanonicalData.hash(List.of("POLICY_VERIFIED_FACTS_V1", request.resolutionRequest(), request.factsByRuleType()));
    }
}
