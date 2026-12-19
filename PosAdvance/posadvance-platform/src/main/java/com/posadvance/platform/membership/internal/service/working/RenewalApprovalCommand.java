package com.posadvance.platform.membership.internal.service.working;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.workflow.api.ApprovalCommandHandler;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class RenewalApprovalCommand implements ApprovalCommandHandler {
    private final WorkingRenewalService renewals;
    private final RenewalApprovalExecution execution;
    private final ObjectMapper mapper;

    @Override
    public Set<String> types() {
        return Set.of(RenewalApprovalExecution.COMMAND);
    }

    @Override
    public boolean requiresManualReview() {
        return true;
    }

    @Override
    public boolean groupScoped(String arguments) {
        return "GROUP".equals(renewals.find(read(arguments).getFirst()).getWorkingScope());
    }

    @Override
    public boolean allowsRequesterReview(String arguments, CurrentActorContext requester) {
        return renewals.allowsCreatorReview(renewals.find(read(arguments).getFirst()), requester);
    }

    @Override
    public boolean eligibleReviewer(String arguments, CurrentActorContext reviewer) {
        return renewals.eligibleReviewer(renewals.find(read(arguments).getFirst()), reviewer);
    }

    @Override
    public Prepared prepare(String type, String arguments, CurrentActorContext requester) {
        var values = read(arguments);
        var renewal = renewals.find(values.getFirst());
        renewals.validateForApproval(renewal, requester, values.getLast());
        // Người lập có thể ở cấp trên của kỳ đích (GROUP lập cho Store con):
        // merchant của workflow là merchant đích trong nhánh, không phải
        // merchant của người lập. Kỳ GROUP giữ merchant null + groupScoped.
        String merchantId = renewals.branchMerchantId(renewal);
        if (merchantId == null && !"GROUP".equals(renewal.getWorkingScope()))
            throw new BusinessException("NO_ELIGIBLE_APPROVER", HttpStatus.UNPROCESSABLE_ENTITY);
        String storeId = "STORE".equals(renewal.getWorkingScope()) ? renewal.getWorkingSpaceId() : null;
        return new Prepared(merchantId, storeId, List.of(), List.of(renewal.getRoleId()), List.of(),
                Map.of("renewalId", renewal.getRenewalId(), "renewalVersion", renewal.getVersion().toString(),
                        "signedHash", renewal.getContentHash()));
    }

    @Override
    public Object replay(String type, String arguments) {
        var values = read(arguments);
        return execution.submitForReview(values.getFirst(), values.getLast());
    }

    @Override
    public boolean sourceOwnsWithdrawal() { return true; }

    @Override
    public boolean sourceWithdrawn(String arguments) {
        var values = read(arguments);
        return renewals.isProposalCancelled(values.getFirst(), values.getLast());
    }

    @Override
    public boolean supportsCorrection() { return true; }

    @Override
    public void onReturnedForCorrection(String arguments, String reviewerId, String reason) {
        var values = read(arguments);
        renewals.returnFromWorkflow(values.getFirst(), values.getLast(), reviewerId, reason);
    }

    @Override
    public void onRejected(String arguments, String reviewerId, String reason) {
        var values = read(arguments);
        renewals.rejectFromWorkflow(values.getFirst(), values.getLast(), reviewerId, reason);
    }

    private List<String> read(String arguments) {
        try {
            var json = mapper.readTree(arguments);
            if (json != null && json.isArray() && json.size() == 2
                    && json.get(0).isTextual() && json.get(1).isTextual()) {
                return List.of(json.get(0).asText(), json.get(1).asText());
            }
        } catch (IOException ex) {
            throw invalid();
        }
        throw invalid();
    }

    private BusinessException invalid() {
        return new BusinessException("RENEWAL_APPROVAL_PROPOSAL_INVALID", HttpStatus.BAD_REQUEST);
    }
}
