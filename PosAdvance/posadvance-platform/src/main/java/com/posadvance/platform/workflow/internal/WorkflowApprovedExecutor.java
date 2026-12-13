package com.posadvance.platform.workflow.internal;

import com.posadvance.platform.workflow.internal.persistence.ApprovalRequest;
import com.posadvance.platform.workflow.internal.persistence.ApprovalRequestRepository;
import com.posadvance.platform.workflow.internal.persistence.WorkflowInbox;
import com.posadvance.platform.workflow.internal.persistence.WorkflowInboxRepository;

import com.posadvance.platform.workflow.api.WorkflowBridgeContracts.*;
import com.posadvance.platform.common.context.*;
import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.common.spi.AuthorizationFenceApi;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import java.time.Instant;
import java.util.*;

@Service
@RequiredArgsConstructor
public class WorkflowApprovedExecutor {
    private final ApprovalRequestRepository requests;
    private final WorkflowInboxRepository inbox;
    private final WorkflowLifecycle lifecycle;
    private final ApprovalCommandRegistry registry;
    private final WorkflowSubmission submission;
    private final AuthorizationFenceApi fences;
    private final MemberContextApi memberContext;
    private final ApprovalCanonical canonical;
    private final ObjectMapper mapper;
    private final EntityManager em;

    private void verifyEngine(ApprovalRequest r, Apply c) {
        if (c.jobKey() <= 0 || !"applyApprovedCommand".equals(c.elementId())
                || !Objects.equals(r.getProcessInstanceKey(), c.processInstanceKey())
                || !Objects.equals(r.getProcessDefinitionKey(), c.definitionKey())
                || !Objects.equals(r.getDecisionRef(), c.decisionRef()) || !"APPROVE".equals(r.getDecision()))
            throw WorkflowSubmission.error("WORKFLOW_CORRELATION_MISMATCH", HttpStatus.CONFLICT);
    }

    @Transactional
    public Result apply(Apply command) {
        var initial = lifecycle.get(command.requestId());
        verifyEngine(initial, command);
        // Safe retry after source commit, before version checks that the first apply
        // intentionally changed.
        if ("APPLIED".equals(initial.getStatus()))
            return new Result(initial.getRequestId(), "APPLIED");
        if (!"APPROVED_PENDING_APPLY".equals(initial.getStatus())
                || !"MANUAL_APPROVAL".equals(initial.getApprovalMode()))
            throw denied();
        CurrentActorContext requesterSnapshot = lifecycle.requester(initial);
        CurrentActorContext reviewer;
        CurrentActorContext reviewerSnapshot;
        try {
            reviewerSnapshot = mapper.readValue(initial.getApproverContext(), CurrentActorContext.class);
        } catch (Exception ex) {
            throw denied();
        }
        requireParticipantsMatchRequest(initial, requesterSnapshot, reviewerSnapshot);
        var requester = memberContext.resolveWorkflowMember(requesterSnapshot);
        reviewer = memberContext.resolveWorkflowMember(reviewerSnapshot);
        var handler = registry.handler(initial.getCommandType());
        var before = handler.prepare(initial.getCommandType(), initial.getProposal(), requester);
        List<CurrentActorContext> participants = new ArrayList<>(before.targets());
        participants.add(requester);
        participants.add(reviewer);
        return submission.withinScope(initial.getMerchantId(), initial.getGroupId(), before.storeScopes(), participants, before.roleIds(),
                before.permissionIds(), before.identityUsers(), () -> {
                    var r = requests.lockById(command.requestId()).orElseThrow();
                    em.refresh(r, LockModeType.PESSIMISTIC_WRITE);
                    verifyEngine(r, command);
                    if ("APPLIED".equals(r.getStatus()))
                        return new Result(r.getRequestId(), "APPLIED");
                    if (!"APPROVED_PENDING_APPLY".equals(r.getStatus()) || r.getExpiresAt() == null
                            || !r.getExpiresAt().isAfter(Instant.now()))
                        throw denied();
                    requireParticipantsMatchRequest(r, requesterSnapshot, reviewerSnapshot);
                    // Fence phải giữ thứ tự khóa toàn bộ participants trước khi khóa lại từng
                    // context.
                    var a = memberContext.lockWorkflowMember(requester);
                    var approver = memberContext.lockWorkflowMember(reviewer);
                    submission.require(a, r.getRequestPermission());
                    if (!submission.canReview(r, approver)) throw denied();
                    var fresh = handler.prepare(r.getCommandType(), r.getProposal(), a);
                    if (!r.getSourceEvidence().equals(submission.evidence(fresh, a))
                            || !r.getProposalHash().equals(ApprovalCanonical.hash(r.getProposal())))
                        throw denied();
                    String message = "apply:" + command.jobKey();
                    String hash = ApprovalCanonical.hash(canonical.json(command));
                    var seen = inbox.findById(message);
                    if (seen.isPresent())
                        throw denied();
                    ApprovalExecutionScope.CURRENT.set(r);
                    ApprovalExecutionScope.REPLAY_ENTRY.set(true);
                    try {
                        Object result = handler.replay(r.getCommandType(), r.getProposal());
                        if (Boolean.TRUE.equals(ApprovalExecutionScope.REPLAY_ENTRY.get()))
                            throw denied();
                        r.setResult(canonical.json(result));
                        r.setStatus("APPLIED");
                        requests.saveAndFlush(r);
                        submission.event(r, approver, "APPLIED", r.getDecisionRef());
                        var receipt = new WorkflowInbox();
                        receipt.setMessageId(message);
                        receipt.setRequestId(r.getRequestId());
                        receipt.setPayloadHash(hash);
                        receipt.setReceivedAt(Instant.now());
                        inbox.save(receipt);
                        return new Result(r.getRequestId(), r.getStatus());
                    } finally {
                        ApprovalExecutionScope.REPLAY_ENTRY.remove();
                        ApprovalExecutionScope.CURRENT.remove();
                    }
                });
    }

    private void requireParticipantsMatchRequest(ApprovalRequest request, CurrentActorContext requester,
            CurrentActorContext approver) {
        if (requester == null || approver == null
                || !Objects.equals(request.getRequesterMembershipId(), requester.membershipId())
                || !Objects.equals(request.getRequesterUserId(), requester.subject())
                || request.getRequesterDomain() != requester.membershipDomain()
                || !Objects.equals(request.getApproverMembershipId(), approver.membershipId())
                || !Objects.equals(request.getApproverUserId(), approver.subject())
                || !WorkflowSubmission.matches(request, requester)
                || !WorkflowSubmission.matches(request, approver)
                || !Objects.equals(request.getStoreId(), requester.storeId())
                || !Objects.equals(request.getStoreId(), approver.storeId())) {
            throw denied();
        }
    }

    private static RuntimeException denied() {
        return WorkflowSubmission.error("APPROVED_SOURCE_REVALIDATION_FAILED", HttpStatus.CONFLICT);
    }
}
