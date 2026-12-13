package com.posadvance.platform.policy.api.dto;

import com.posadvance.platform.policy.api.enums.*;
import java.util.Map;

/** Domain-owned operation/facts contract; never deserialize this as a client-supplied trusted request. */
public record PolicyRuntimeRequest(PolicyResolutionRequest resolutionRequest, PolicyEvaluationContext context,
        PolicyEvaluationPurpose purpose, PolicyEvaluationComposition composition,
        Map<String, PolicyEvaluationFacts> factsByRuleType) {
    public PolicyRuntimeRequest { factsByRuleType = factsByRuleType == null ? Map.of() : Map.copyOf(factsByRuleType); }
}
