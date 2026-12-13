package com.posadvance.platform.workflow.internal;

import com.posadvance.platform.workflow.internal.persistence.ApprovalRequest;
import com.posadvance.platform.workflow.internal.persistence.ApprovalRequestRepository;
import com.posadvance.platform.workflow.api.ApprovalApi;
import com.posadvance.platform.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.http.HttpStatus;
@Service @RequiredArgsConstructor
class ApprovalReceipts implements ApprovalApi {
    private final ApprovalRequestRepository requests;
    private final com.fasterxml.jackson.databind.ObjectMapper mapper;
    public Evidence currentExecution() {var r=current();return new Evidence(r.getRequestId(),r.getProposalHash());}
    public com.posadvance.platform.common.context.CurrentActorContext currentManualReviewer() {
        var receipt = current();
        if (!"MANUAL_APPROVAL".equals(receipt.getApprovalMode()) || !"APPROVE".equals(receipt.getDecision())
                || !"APPROVED_PENDING_APPLY".equals(receipt.getStatus()) || receipt.getApproverContext() == null) {
            throw denied();
        }
        try {
            return mapper.readValue(receipt.getApproverContext(),
                    com.posadvance.platform.common.context.CurrentActorContext.class);
        } catch (java.io.IOException ex) {
            throw denied();
        }
    }
    @Override
    public String currentManualDecisionReason() {
        currentManualReviewer();
        return current().getDecisionReason();
    }

    private ApprovalRequest current() {
        var r=ApprovalExecutionScope.CURRENT.get();
        if(r==null || !TransactionSynchronizationManager.isActualTransactionActive())throw denied();return r;
    }
    public void bindCurrentResource(String id) {
        var r=current();if(id==null || (r.getBoundResource()!=null && !id.equals(r.getBoundResource())))throw denied();r.setBoundResource(id);
    }
    public void requireCurrentCommand(String type) {var r=current();if(!type.equals(r.getCommandType()) || !"APPROVED_PENDING_APPLY".equals(r.getStatus()))throw denied();}
    public void requireGrantExecution() {
        var r=current();if(!java.util.Set.of("ROLE_REPLACE","ROLE_ADD","MERCHANT_INVITATION","STORE_INVITATION","STORE_ROLE_REPLACE","STORE_ROLE_ASSIGN").contains(r.getCommandType()))throw denied();
    }
    public void requireInvitationExecution(String commandType, String merchantId, String invitationId, String requesterMembershipId) {
        var receipt = current();
        if (commandType == null || merchantId == null || invitationId == null || requesterMembershipId == null
                || !java.util.Set.of("MERCHANT_INVITATION", "STORE_INVITATION", "GROUP_INVITATION").contains(commandType)
                || !commandType.equals(receipt.getCommandType()) || !"APPLIED".equals(receipt.getStatus())
                || !merchantId.equals(invitationScope(receipt)) || !invitationId.equals(receipt.getBoundResource())
                || !requesterMembershipId.equals(receipt.getRequesterMembershipId())) {
            throw denied();
        }
    }
    @Transactional public void acceptApprovedInvitation(String requestId,String merchant,String inviter,String invitation,String approvedProposalHash,Runnable nativeMutation) {
        if(requestId==null || nativeMutation==null || ApprovalExecutionScope.CURRENT.get()!=null)throw denied();
        var r=verified(requestId,merchant,inviter,invitation,approvedProposalHash);
        ApprovalExecutionScope.CURRENT.set(r);try{nativeMutation.run();}finally{ApprovalExecutionScope.CURRENT.remove();}
    }
    @Transactional(readOnly=true) public void verifyInvitationApproval(String requestId,String merchant,String inviter,String invitation,String hash) {
        verified(requestId,merchant,inviter,invitation,hash);
    }
    @Transactional(readOnly=true) public InvitationProof invitationProof(String requestId,String merchant,String inviter,String invitation,String hash) {
        var r=verified(requestId,merchant,inviter,invitation,hash);
        try {
            if (!hash.equals(ApprovalCanonical.hash(r.getProposal()))) throw denied();
            var actor=mapper.readValue(r.getRequesterContext(),com.posadvance.platform.common.context.CurrentActorContext.class);
            if (actor == null || !inviter.equals(actor.membershipId()) || !WorkflowSubmission.matches(r, actor)
                    || !java.util.Objects.equals(r.getRequesterUserId(),actor.subject())
                    || r.getRequesterDomain()!=actor.membershipDomain()) throw denied();
            return new InvitationProof(r.getCommandType(),r.getProposal(),r.getSourceEvidence(),actor);
        } catch (java.io.IOException | NullPointerException ex) { throw denied(); }
    }
    private ApprovalRequest verified(String requestId,String merchant,String inviter,String invitation,String hash) {
        if(requestId==null || merchant==null || inviter==null || invitation==null || hash==null)throw denied();
        return requests.findById(requestId).filter(x->"APPLIED".equals(x.getStatus()) && java.util.Set.of("MERCHANT_INVITATION","STORE_INVITATION","GROUP_INVITATION").contains(x.getCommandType())
            && merchant.equals(invitationScope(x)) && inviter.equals(x.getRequesterMembershipId()) && invitation.equals(x.getBoundResource()) && hash.equals(x.getProposalHash())).orElseThrow(ApprovalReceipts::denied);
    }
    private static String invitationScope(ApprovalRequest row) {
        return "GROUP_INVITATION".equals(row.getCommandType()) ? row.getGroupId() : row.getMerchantId();
    }
    private static BusinessException denied() {return new BusinessException("VERIFIED_APPROVAL_EXECUTION_REQUIRED",HttpStatus.FORBIDDEN);}
}
