package com.posadvance.platform.workflow.internal;

import com.posadvance.platform.workflow.internal.persistence.ApprovalRequest;
import com.posadvance.platform.workflow.internal.persistence.ApprovalRequestRepository;
import com.posadvance.platform.workflow.api.*;
import com.posadvance.platform.workflow.api.WorkflowBridgeContracts.*;
import com.posadvance.platform.common.context.*;
import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.common.spi.AuthorizationFenceApi;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.data.domain.PageRequest;
import java.time.*;
import java.util.*;

@Service
@RequiredArgsConstructor
public class WorkflowLifecycle implements WorkflowSourceReconciliationApi {
    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;
    private final ApprovalRequestRepository requests;
    private final CurrentActorContextProvider actors;
    private final MemberContextApi memberContext;
    private final WorkflowSubmission submission;
    private final ApprovalCommandRegistry registry;
    private final AuthorizationFenceApi fences;
    private final ObjectMapper mapper;
    private final ApprovalCanonical canonical;
    @Value("${workflow.camunda.process-definition-key:0}")
    private long definitionKey;
    @Value("${workflow.approval.request-ttl:PT0S}")
    private Duration ttl;

    CurrentActorContext requester(ApprovalRequest r) {
        try {
            return mapper.readValue(r.getRequesterContext(), CurrentActorContext.class);
        } catch (java.io.IOException ex) {
            throw WorkflowSubmission.error("APPROVAL_ACTOR_CONTRACT_MISSING", HttpStatus.CONFLICT);
        }
    }

    ApprovalRequest get(String id) {
        return requests.findById(id)
                .orElseThrow(() -> WorkflowSubmission.error("APPROVAL_ACCESS_DENIED", HttpStatus.FORBIDDEN));
    }

    private CurrentActorContext reviewer(ApprovalRequest r) {
        var actor = submission.scoped(actors.current(), r.getStoreId(), r.getGroupId());
        if (!WorkflowSubmission.matches(r, actor))
            throw WorkflowSubmission.error("APPROVAL_SCOPE_DENIED", HttpStatus.FORBIDDEN);
        if (!submission.canReview(r, actor))
            throw WorkflowSubmission.error("APPROVAL_REVIEWER_DENIED", HttpStatus.FORBIDDEN);
        return actor;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> inbox(int page, int size, String type) {
        var actor = memberContext.refreshCurrentContext(actors.current());
        var pageable = PageRequest.of(page, Math.min(size, 100));
        if (type != null && !type.matches("[A-Z0-9_]{1,80}")) {
            throw WorkflowSubmission.error("APPROVAL_TYPE_INVALID", HttpStatus.BAD_REQUEST);
        }
        var rows = requests.findPendingForReview(type, actor.merchantId() == null ? actor.groupId() : null,
                actor.merchantId(), "STORE".equals(actor.membershipScope()) ? actor.storeId() : null, pageable);
        return rows.stream()
                .filter(r -> WorkflowSubmission.matches(r, actor))
                .filter(r -> {
                    try {
                        reviewer(r);
                        return true;
                    } catch (com.posadvance.platform.common.exception.BusinessException ex) {
                        return false;
                    }
                })
                .map(r -> Map.<String, Object>of("requestId", r.getRequestId(), "type", r.getCommandType(), "version",
                        r.getVersion(), "status", r.getStatus(), "createdAt", r.getCreatedAt()))
                .toList();
    }

    private ApprovalRequest locked(String id) {
        var r = requests.lockById(id).orElseThrow();
        entityManager.refresh(r, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        return r;
    }

    @Transactional
    public Result claim(String id, long version) {
        return update(id, version, (r, a) -> {
            if (r.getClaimedBy() != null && !r.getClaimedBy().equals(a.subject()))
                throw WorkflowSubmission.error("TASK_ALREADY_CLAIMED", HttpStatus.CONFLICT);
            r.setClaimedBy(a.subject());
            submission.enqueue(r, "ASSIGN");
            submission.event(r, a, "CLAIMED", r.getUserTaskKey().toString());
            return new Result(id, r.getStatus());
        });
    }

    @Transactional
    public Result decide(String id, Decision decision) {
        return decide(id, decision, false);
    }

    @Transactional
    public Result returnForCorrection(String id, Decision decision) {
        return decide(id, decision, true);
    }

    private Result decide(String id, Decision decision, boolean correction) {
        if (decision == null || decision.approve() == null || decision.version() < 0 || decision.reason() == null
                || decision.reason().isBlank() || decision.reason().length() > 1000)
            throw WorkflowSubmission.error("DECISION_REASON_REQUIRED", HttpStatus.BAD_REQUEST);
        return update(id, decision.version(), (r, a) -> {
            if (correction && (Boolean.TRUE.equals(decision.approve())
                    || !registry.handler(r.getCommandType()).supportsCorrection())) {
                throw WorkflowSubmission.error("APPROVAL_CORRECTION_UNSUPPORTED", HttpStatus.CONFLICT);
            }
            if (r.getClaimedBy() != null && !r.getClaimedBy().equals(a.subject()))
                throw WorkflowSubmission.error("TASK_ALREADY_CLAIMED", HttpStatus.CONFLICT);
            r.setClaimedBy(a.subject());
            r.setApproverUserId(a.subject());
            r.setApproverMembershipId(a.membershipId());
            r.setApproverContext(json(a));
            r.setDecisionRef(UUID.randomUUID().toString());
            r.setDecision(decision.approve() ? "APPROVE" : "REJECT");
            r.setDecisionReason(decision.reason().trim());
            r.setCorrectionRequested(correction);
            r.setStatus("DECISION_PENDING_COMPLETION");
            submission.event(r, a, "DECISION_REQUESTED", json(Map.of("decisionRef", r.getDecisionRef(), "reason",
                    decision.reason(), "decision", r.getDecision(), "correctionRequested", correction)));
            submission.enqueue(r, "COMPLETE");
            return new Result(id, r.getStatus());
        });
    }

    private Result update(String id, long expected,
            java.util.function.BiFunction<ApprovalRequest, CurrentActorContext, Result> action) {
        var initial = get(id);
        var reviewer = reviewer(initial);
        var requestActor = memberContext.resolveWorkflowMember(requester(initial));
        var prepared = registry.handler(initial.getCommandType()).prepare(initial.getCommandType(),
                initial.getProposal(), requestActor);
        List<CurrentActorContext> participants = new ArrayList<>(prepared.targets());
        participants.add(requestActor);
        participants.add(reviewer);
        return submission.withinScope(initial.getMerchantId(), initial.getGroupId(), prepared.storeScopes(), participants, prepared.roleIds(),
                prepared.permissionIds(), prepared.identityUsers(), () -> {
                    var r = locked(id);
                    var a = memberContext.lockWorkflowMember(reviewer);
                    var requester = memberContext.lockWorkflowMember(requestActor);
                    if (!submission.canReview(r, a))
                        throw WorkflowSubmission.error("APPROVAL_REVIEWER_DENIED", HttpStatus.FORBIDDEN);
                    submission.require(requester, r.getRequestPermission());
                    if (!Objects.equals(r.getVersion(), expected) || !"PENDING_APPROVAL".equals(r.getStatus())
                            || r.getProcessInstanceKey() == null || r.getUserTaskKey() == null)
                        throw WorkflowSubmission.error("APPROVAL_VERSION_OR_TASK_CHANGED", HttpStatus.CONFLICT);
                    if (r.getExpiresAt() == null || !r.getExpiresAt().isAfter(Instant.now()))
                        throw WorkflowSubmission.error("APPROVAL_EXPIRED", HttpStatus.CONFLICT);
                    var fresh = registry.handler(r.getCommandType()).prepare(r.getCommandType(), r.getProposal(),
                            requester);
                    if (!Objects.equals(r.getSourceEvidence(), submission.evidence(fresh, requestActor))) {
                        r.setStatus("STALE");
                        submission.event(r, a, "STALE", "SOURCE_CHANGED");
                        submission.enqueue(r, "CANCEL");
                        return new Result(id, "STALE");
                    }
                    return action.apply(r, a);
                });
    }

    @Transactional
    public Result cancel(String id, long version) {
        return requesterUpdate(id, version, (r, a) -> {
            if (registry.handler(r.getCommandType()).sourceOwnsWithdrawal()) {
                throw WorkflowSubmission.error("CANCEL_FROM_BUSINESS_SOURCE_REQUIRED", HttpStatus.CONFLICT);
            }
            if (!Set.of("PENDING_START", "PENDING_CONFIGURATION", "AWAITING_TASK", "PENDING_APPROVAL")
                    .contains(r.getStatus()))
                throw WorkflowSubmission.error("DECIDED_APPROVAL_IMMUTABLE", HttpStatus.CONFLICT);
            r.setStatus("CANCEL_REQUESTED");
            submission.event(r, a, "CANCEL_REQUESTED", "REQUESTER_CANCEL");
            submission.enqueue(r, "CANCEL");
            return new Result(id, r.getStatus());
        });
    }

    @Override
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void withdrawSourceMail(String commandType, Object... arguments) {
        String hash = ApprovalCanonical.hash(canonical.args(arguments));
        var handler = registry.handler(commandType);
        for (var request : requests.findByCommandTypeAndProposalHash(commandType, hash)) {
            if (handler.sourceWithdrawn(request.getProposal())) submission.withdrawNotice(request.getRequestId());
        }
    }

    /** Entry point for authoritative source reconcilers. No user-supplied decision is accepted here. */
    @Override
    @Transactional
    public void reconcileSourceWithdrawal(String commandType, Object... arguments) {
        var states = Set.of("PENDING_START", "PENDING_CONFIGURATION", "AWAITING_TASK", "PENDING_APPROVAL",
                "DECISION_PENDING_COMPLETION", "APPROVED_PENDING_APPLY");
        String hash = ApprovalCanonical.hash(canonical.args(arguments));
        for (var observed : requests.findByCommandTypeAndProposalHashAndStatusIn(commandType, hash, states)) {
            var request = locked(observed.getRequestId());
            if (!states.contains(request.getStatus()) || !hash.equals(request.getProposalHash())
                    || !registry.handler(commandType).sourceWithdrawn(request.getProposal())) continue;
            if (request.getProcessDefinitionKey() == null || "PENDING_CONFIGURATION".equals(request.getStatus())) {
                request.setStatus("CANCELLED");
                submission.event(request, requester(request), "CANCELLED", "SOURCE_WITHDRAWN");
            } else {
                request.setStatus("CANCEL_REQUESTED");
                submission.event(request, requester(request), "CANCEL_REQUESTED", "SOURCE_WITHDRAWN");
                submission.enqueue(request, "CANCEL");
            }
        }
    }

    @Transactional
    public Result retryConfiguration(String id, long version) {
        return requesterUpdate(id, version, (r, a) -> {
            if (submission.withdrawn(r) || !"PENDING_CONFIGURATION".equals(r.getStatus())
                    || definitionKey <= 0 || ttl == null || ttl.isZero()
                    || ttl.isNegative())
                throw WorkflowSubmission.error("WORKFLOW_CONFIGURATION_REQUIRED", HttpStatus.SERVICE_UNAVAILABLE);
            r.setProcessDefinitionKey(definitionKey);
            r.setExpiresAt(Instant.now().plus(ttl));
            r.setStatus("PENDING_START");
            submission.enqueue(r, "START");
            return new Result(id, r.getStatus());
        });
    }

    private Result requesterUpdate(String id, long version,
            java.util.function.BiFunction<ApprovalRequest, CurrentActorContext, Result> action) {
        var initial = get(id);
        var actor = submission.scoped(actors.current(), initial.getStoreId(), initial.getGroupId());
        if (actor.membershipDomain() != initial.getRequesterDomain()
                || !Objects.equals(actor.membershipId(), initial.getRequesterMembershipId())
                || !Objects.equals(actor.subject(), initial.getRequesterUserId())
                || !WorkflowSubmission.matches(initial, actor))
            throw WorkflowSubmission.error("APPROVAL_ACCESS_DENIED", HttpStatus.FORBIDDEN);
        return submission.withinScope(initial.getMerchantId(), initial.getGroupId(),
                initial.getStoreId() == null ? List.of() : List.of(initial.getStoreId()), List.of(actor),
                List.of(), List.of(), List.of(), () -> {
                    var r = locked(id);
                    var current = memberContext.lockWorkflowMember(actor);
                    if (current.membershipDomain() != r.getRequesterDomain()
                            || !Objects.equals(current.membershipId(), r.getRequesterMembershipId())
                            || !Objects.equals(current.subject(), r.getRequesterUserId())
                            || !WorkflowSubmission.matches(r, current)
                            || !Objects.equals(current.storeId(), r.getStoreId())
                            || !Objects.equals(version, r.getVersion()))
                        throw WorkflowSubmission.error("APPROVAL_ACCESS_DENIED", HttpStatus.FORBIDDEN);
                    submission.require(current, r.getRequestPermission());
                    return action.apply(r, current);
                });
    }

    @Transactional
    public void expireDue(String id) {
        var r = locked(id);
        if (r.getExpiresAt() != null && !r.getExpiresAt().isAfter(Instant.now())
                && Set.of("PENDING_START", "AWAITING_TASK", "PENDING_APPROVAL").contains(r.getStatus())) {
            r.setStatus("EXPIRED");
            submission.event(r, requester(r), "EXPIRED", "SERVER_CLOCK");
            submission.enqueue(r, "CANCEL");
        }
    }

    @Transactional
    public void failExecution(String id, String status, String reason) {
        var r = locked(id);
        if (!"APPROVED_PENDING_APPLY".equals(r.getStatus()))
            return;
        r.setStatus(status);
        submission.event(r, requester(r), status, reason);
    }

    private String json(Object v) {
        try {
            return mapper.writeValueAsString(v);
        } catch (java.io.IOException ex) {
            throw new IllegalArgumentException(ex);
        }
    }
}
