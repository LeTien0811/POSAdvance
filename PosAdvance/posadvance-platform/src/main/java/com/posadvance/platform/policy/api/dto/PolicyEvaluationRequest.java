package com.posadvance.platform.policy.api.dto;

import com.posadvance.platform.policy.api.enums.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.Map;

/** Java-only contract. Do not deserialize arbitrary client snapshots/facts into this API. */
public record PolicyEvaluationRequest(
        @NotNull PolicyResolutionRequest resolutionRequest,
        @NotNull PolicyResolutionResponse resolution,
        @NotNull PolicyEvaluationMode evaluationMode,
        @NotNull PolicyEvaluationPurpose purpose,
        @NotNull PolicyEvaluationComposition composition,
        @NotNull @Valid PolicyEvaluationContext context,
        Map<String, PolicyEvaluationFacts> factsByRuleType) {
    public PolicyEvaluationRequest {
        factsByRuleType = factsByRuleType == null ? Map.of() : Map.copyOf(factsByRuleType);
    }
}
