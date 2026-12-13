package com.posadvance.platform.membership.internal.service.working;

import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.membership.internal.dto.renewal.RenewalResponse;
import com.posadvance.platform.workflow.api.ApprovalApi;
import com.posadvance.platform.workflow.api.RequiresApproval;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class RenewalApprovalExecution {
    static final String COMMAND = "WORKING_RENEWAL";

    private final ApprovalApi approvals;
    private final CurrentActorContextProvider actors;
    private final WorkingRenewalService renewals;

    @RequiresApproval(type = COMMAND, requestPermission = WorkingRenewalService.MANAGE,
            approvalPermission = WorkingRenewalService.APPROVE)
    public RenewalResponse submitForReview(String renewalId, String signedHash) {
        approvals.requireCurrentCommand(COMMAND);
        approvals.bindCurrentResource(renewalId);
        return renewals.applyDecision(renewalId, signedHash, actors.current(), approvals.currentManualReviewer(),
                approvals.currentManualDecisionReason());
    }
}
