package com.posadvance.platform.workflow.api;

/**
 * Internal capability. Implementations validate persisted receipts; there is no
 * public bypass flag.
 */
public interface ApprovalApi {
    record InvitationProof(String commandType, String proposal, String sourceEvidence,
            com.posadvance.platform.common.context.CurrentActorContext requester) {
    }
    record Evidence(String requestId, String proposalHash) {
    }

    Evidence currentExecution();

    com.posadvance.platform.common.context.CurrentActorContext currentManualReviewer();

    String currentManualDecisionReason();

    void bindCurrentResource(String id);

    void requireGrantExecution();

    /** Chỉ dùng khi xử lý lời mời đã được xác minh phê duyệt trong transaction hiện tại. */
    void requireInvitationExecution(String commandType, String merchantId, String invitationId, String requesterMembershipId);

    void requireCurrentCommand(String commandType);

    void verifyInvitationApproval(String requestId, String merchantId, String inviterMembership, String invitationId,
            String approvedProposalHash);

    /** Nội bộ: đọc proposal và bằng chứng từ receipt APPLIED đã đối chiếu lời mời. */
    InvitationProof invitationProof(String requestId, String merchantId, String inviterMembership, String invitationId,
            String approvedProposalHash);

    void acceptApprovedInvitation(String requestId, String merchantId, String inviterMembership, String invitationId,
            String approvedProposalHash, Runnable nativeMutation);
}
