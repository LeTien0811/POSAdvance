package com.posadvance.platform.policy.api;

import com.posadvance.platform.policy.api.dto.*;

/** Authorized management DRY_RUN. No snapshots accepted from external callers. No business writes. */
public interface PolicySimulationApi {
    PolicySimulationResponse simulatePolicy(PolicySimulationRequest request);
    PolicyComparisonResponse compareEvaluations(PolicyComparisonRequest request);
    RuleSetValidationResult validateRuleSet(RuleSetValidationRequest request);
    PolicyPublishImpactResponse previewPublishImpact(PolicyPublishImpactRequest request);
}
