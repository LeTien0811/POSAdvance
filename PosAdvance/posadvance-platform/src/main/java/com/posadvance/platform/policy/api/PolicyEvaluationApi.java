package com.posadvance.platform.policy.api;

import com.posadvance.platform.policy.api.dto.PolicyEvaluationRequest;
import com.posadvance.platform.policy.api.dto.PolicyEvaluationResponse;

/** Internal Java execution API. Domains authorize actions and supply authoritative facts; no HTTP binding. */
public interface PolicyEvaluationApi {
    PolicyEvaluationResponse evaluate(PolicyEvaluationRequest request);
}
