package com.posadvance.platform.policy.internal.runtime;

import com.posadvance.platform.policy.api.dto.*;
import lombok.RequiredArgsConstructor;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.*;
import org.springframework.stereotype.Component;

/** Observes existing method boundaries; never intercepts business arguments or changes returned values. */
@Aspect
@Component
@RequiredArgsConstructor
public class PolicyRuntimeObservationAspect {
    private final PolicyRuntimeTelemetry telemetry;

    @Around("execution(public * com.posadvance.platform.policy.internal.resolution.PolicyContextResolutionService.resolve(..)) || "
            + "execution(public * com.posadvance.platform.policy.internal.resolution.PolicyContextResolutionService.resolveInManagementReadSnapshot(..))")
    public Object resolver(ProceedingJoinPoint call) throws Throwable { return observe(call, "resolver"); }

    @Around("execution(public * com.posadvance.platform.policy.internal.evaluation.PolicyEvaluationService.evaluate(..))")
    public Object evaluator(ProceedingJoinPoint call) throws Throwable { return observe(call, "evaluator"); }

    @Around("execution(public * com.posadvance.platform.policy.internal.runtime.PolicyParameterSetLoader.load(..))")
    public Object parameters(ProceedingJoinPoint call) throws Throwable { return observe(call, "parameter_load"); }

    @Around("execution(public * com.posadvance.platform.policy.internal.application.PolicyApprovalService.publishApproved(..))")
    public Object publication(ProceedingJoinPoint call) throws Throwable { return observe(call, "publish"); }

    @Around("execution(public * com.posadvance.platform.policy.internal.application.PolicyAssignmentService.create(..)) || "
            + "execution(public * com.posadvance.platform.policy.internal.application.PolicyAssignmentService.update(..)) || "
            + "execution(public * com.posadvance.platform.policy.internal.application.PolicyAssignmentService.changeBinding(..)) || "
            + "execution(public * com.posadvance.platform.policy.internal.application.PolicyAssignmentService.enable(..)) || "
            + "execution(public * com.posadvance.platform.policy.internal.application.PolicyAssignmentService.disable(..)) || "
            + "execution(public * com.posadvance.platform.policy.internal.application.PolicyAssignmentService.unassign(..))")
    public Object assignment(ProceedingJoinPoint call) throws Throwable { return observe(call, "assignment"); }

    private Object observe(ProceedingJoinPoint call, String stage) throws Throwable {
        try (var correlation = telemetry.openCorrelation()) {
            return observeCurrent(call, stage);
        }
    }

    private Object observeCurrent(ProceedingJoinPoint call, String stage) throws Throwable {
        long started = System.nanoTime(); String outcome = "failure";
        try {
            Object result = call.proceed();
            // Returned write methods may still be rolled back by an outer transaction. Never label them committed.
            outcome = "returned";
            try {
                if (result instanceof PolicyResolutionResponse response) {
                    outcome = response.resolutionStatus().name().toLowerCase(java.util.Locale.ROOT);
                    response.diagnostics().forEach(d -> telemetry.diagnostic(d.code()));
                } else if (result instanceof PolicyEvaluationResponse response) {
                    outcome = response.decision().name().toLowerCase(java.util.Locale.ROOT);
                    response.violations().forEach(v -> telemetry.diagnostic(v.ruleCode()));
                } else if (result instanceof PolicyParameterSetLoader.Loaded loaded) {
                    outcome = loaded.errors().isEmpty() ? "validated" : "unresolved";
                    loaded.errors().values().forEach(telemetry::diagnostic);
                }
            } catch (RuntimeException ignored) { /* Metrics cannot modify the calculation result. */ }
            return result;
        } finally { telemetry.completed(stage, started, outcome); }
    }
}
