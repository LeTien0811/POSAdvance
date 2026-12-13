package com.posadvance.platform.policy.api.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.posadvance.platform.policy.api.enums.PolicyEvaluationDecision;
import java.util.*;

/** ALLOW is a calculation outcome, never evidence of a committed domain transaction. */
public record PolicyRuntimeResponse(PolicyResolutionResponse resolution, PolicyEvaluationResponse evaluation,
        List<PolicyResolutionDiagnostic> diagnostics, String correlationId) {
    public PolicyRuntimeResponse { Objects.requireNonNull(evaluation); diagnostics = List.copyOf(diagnostics); }
    @JsonProperty("decision")
    public PolicyEvaluationDecision decision() { return evaluation.decision(); }
}
