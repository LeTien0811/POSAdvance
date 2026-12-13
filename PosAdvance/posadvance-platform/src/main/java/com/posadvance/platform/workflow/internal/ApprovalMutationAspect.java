package com.posadvance.platform.workflow.internal;

import com.posadvance.platform.workflow.api.RequiresApproval;
import com.posadvance.platform.common.exception.BusinessException;

import lombok.RequiredArgsConstructor;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.*;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.stereotype.Component;
import org.springframework.core.annotation.Order;
import org.springframework.web.context.request.*;
import org.springframework.http.HttpStatus;

@Aspect
@Component
@Order(0)
@RequiredArgsConstructor
class ApprovalMutationAspect {
    private final WorkflowSubmission submission;
    private final ApprovalCanonical canonical;

    @Around("@annotation(rule)")
    public Object guard(ProceedingJoinPoint point, RequiresApproval rule) throws Throwable {
        var execution = ApprovalExecutionScope.CURRENT.get();
        if (execution != null) {
            if (!Boolean.TRUE.equals(ApprovalExecutionScope.REPLAY_ENTRY.get())
                    || !rule.type().equals(execution.getCommandType())
                    || !ApprovalCanonical.hash(canonical.args(point.getArgs())).equals(execution.getProposalHash()))
                throw new BusinessException("UNAPPROVED_NESTED_COMMAND", HttpStatus.FORBIDDEN);
            ApprovalExecutionScope.REPLAY_ENTRY.set(false);
            return point.proceed();
        }
        var attrs = RequestContextHolder.getRequestAttributes();
        String key = attrs instanceof ServletRequestAttributes s ? s.getRequest().getHeader("Idempotency-Key") : null;
        if (key == null || !key.matches("[A-Za-z0-9_.:-]{8,120}"))
            throw new BusinessException("APPROVAL_IDEMPOTENCY_KEY_REQUIRED", HttpStatus.BAD_REQUEST);
        var result = submission.submit(rule, point.getArgs(), key,
                ((MethodSignature) point.getSignature()).getMethod().getReturnType(), point::proceed);
        if (result.requestId() != null)
            throw new PendingApprovalException(result.requestId(), result.pendingStatus());
        return result.result();
    }

}
