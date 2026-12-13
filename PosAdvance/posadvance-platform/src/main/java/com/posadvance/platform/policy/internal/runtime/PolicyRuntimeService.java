package com.posadvance.platform.policy.internal.runtime;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.policy.api.*;
import com.posadvance.platform.policy.api.dto.*;
import com.posadvance.platform.policy.api.enums.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.util.List;

/** Does not own domain authorization or facts. Does not open/commit a domain transaction. */
@Service
@RequiredArgsConstructor
public class PolicyRuntimeService implements PolicyRuntimeApi {
    private final PolicyResolutionApi resolution;
    private final PolicyEvaluationApi evaluation;
    private final PolicyRuntimeTelemetry telemetry;

    @Override
    public PolicyRuntimeResponse resolveAndEvaluate(PolicyRuntimeRequest request) {
        try (var correlation = telemetry.openCorrelation()) {
            return resolveCurrent(request);
        }
    }

    private PolicyRuntimeResponse resolveCurrent(PolicyRuntimeRequest request) {
        if (request == null || request.resolutionRequest() == null || request.context() == null
                || request.context().evaluationTimestamp() == null || request.purpose() == null || request.composition() == null)
            return failure(request, "INVALID_EVALUATION_CONTEXT");
        if (request.resolutionRequest().resolutionMode() != PolicyResolutionMode.LIVE)
            return failure(request, "RUNTIME_LIVE_CONTEXT_REQUIRED");
        if (!request.context().evaluationTimestamp().equals(request.resolutionRequest().effectiveAt()))
            return failure(request, "STALE_POLICY_SNAPSHOT");
        try {
            var selected = resolution.resolve(request.resolutionRequest()); // Uncached, original PM-09 transaction.
            var outcome = evaluation.evaluate(new PolicyEvaluationRequest(request.resolutionRequest(), selected,
                    PolicyEvaluationMode.LIVE, request.purpose(), request.composition(), request.context(), request.factsByRuleType()));
            return new PolicyRuntimeResponse(selected, outcome, selected.diagnostics(), telemetry.correlationId());
        } catch (BusinessException ex) {
            // Preserve established authentication/tenant/validation errors, never convert them to success.
            throw ex;
        } catch (RuntimeException ex) {
            telemetry.runtimeFailure(); // No stack/message/facts/IDs are logged.
            return failure(request, "POLICY_RUNTIME_FAILURE");
        }
    }

    private PolicyRuntimeResponse failure(PolicyRuntimeRequest request, String code) {
        telemetry.diagnostic(code);
        var violation = new PolicyEvaluationViolation(code, null, "Policy runtime could not verify a safe result", null, null);
        var at = request == null || request.context() == null ? null : request.context().evaluationTimestamp();
        var result = new PolicyEvaluationResponse(PolicyEvaluationDecision.UNRESOLVED, List.of(), List.of(violation), null, at, List.of(), null);
        return new PolicyRuntimeResponse(null, result, List.of(new PolicyResolutionDiagnostic(code, null, "ERROR",
                "Policy runtime could not verify a safe result")), telemetry.correlationId());
    }
}
