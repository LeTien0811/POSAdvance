package com.posadvance.platform.workflow.internal;

import com.posadvance.platform.workflow.internal.persistence.ApprovalEvent;
import com.posadvance.platform.workflow.internal.persistence.ApprovalEventRepository;
import com.posadvance.platform.workflow.internal.persistence.ApprovalRequest;
import com.posadvance.platform.workflow.internal.persistence.ApprovalRequestRepository;
import com.posadvance.platform.workflow.internal.persistence.WorkflowDispatch;
import com.posadvance.platform.workflow.internal.persistence.WorkflowDispatchRepository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import com.posadvance.platform.workflow.api.*;
import com.posadvance.platform.common.context.*;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.spi.ScopedPermissionApi;
import com.posadvance.platform.common.spi.AuthorizationFenceApi;
import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;
import com.posadvance.platform.store.api.StoreQueryApi;
import com.posadvance.platform.store.api.dto.StoreStatus;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import java.time.*;
import java.util.*;

@Service
@RequiredArgsConstructor
class WorkflowSubmission {
    record Outcome(Object result, String requestId, String pendingStatus) {
    }

    @PersistenceContext
    private EntityManager entityManager;
    private final ApprovalRequestRepository requests;
    private final ApprovalEventRepository events;
    private final WorkflowDispatchRepository dispatch;
    private final CurrentActorContextProvider actors;
    private final MemberContextApi memberContext;
    private final StoreQueryApi stores;
    private final MerchantStoreAssignmentApi bindings;
    private final ScopedPermissionApi authorization;
    private final AuthorizationFenceApi fences;
    private final com.posadvance.platform.notification.api.NotificationApi notifications;
    private final org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.membership.api.invitation.InvitationDeliveryApi> invitationDelivery;
    private final ApprovalCommandRegistry registry;
    private final ApprovalCanonical canonical;
    private final ObjectMapper mapper;

    @Value("${workflow.camunda.process-definition-key:0}")
    private long definitionKey;

    @Value("${workflow.approval.request-ttl:PT0S}")
    private Duration requestTtl;

    @Transactional
    public Outcome submit(RequiresApproval rule, Object[] arguments, String clientKey, Class<?> resultType,
            ApprovedCommandHandler immediate) {

        var initial = memberContext.refreshCurrentContext(actors.current());

        String payload = canonical.args(arguments), hash = ApprovalCanonical.hash(payload);
        var handler = registry.handler(rule.type());
        String effectiveKey = handler.requiresManualReview() ? hash : clientKey;
        boolean groupScoped = handler.groupScoped(payload);
        if (groupScoped) {
            initial = scoped(initial, null, initial.groupId());
            if (initial.groupId() == null || initial.merchantId() != null) throw scopeDenied();
        } else if (initial.merchantId() == null) throw scopeDenied();
        String tenant = groupScoped ? "GROUP:" + initial.groupId() : initial.merchantId();
        String key = ApprovalCanonical.hash(tenant + "|" + initial.membershipDomain() + "|"
                + initial.membershipId() + "|" + rule.type() + "|" + effectiveKey);

        var prior = requests.findByRequestKey(key);
        // Receipt read is checked before source version validation, so a retry after a
        // committed version bump is safe.
        if (prior.isPresent()) {
            var r = prior.get();
            if (!hash.equals(r.getProposalHash())) {
                throw error("APPROVAL_IDEMPOTENCY_CONFLICT", HttpStatus.CONFLICT);
            }

            var a = scoped(initial, r.getStoreId(), r.getGroupId());
            if (!matches(r, a)) throw scopeDenied();

            require(a, r.getRequestPermission());
            if (!"APPLIED".equals(r.getStatus()))
                return new Outcome(null, r.getRequestId(), r.getStatus());
            try {
                return new Outcome(resultType == Void.TYPE ? null : mapper.readValue(r.getResult(), resultType), null,
                        null);
            } catch (java.io.IOException ex) {
                throw error("APPROVAL_RESULT_INVALID", HttpStatus.CONFLICT);
            }
        }
        var before = handler.prepare(rule.type(), payload, initial);
        var requester = scoped(initial, before.storeId(), groupScoped ? initial.groupId() : null);
        List<CurrentActorContext> participants = new ArrayList<>(before.targets());
        participants.add(requester);
        return withinScope(requester.merchantId(), groupScoped ? requester.groupId() : null, before.storeScopes(), participants, before.roleIds(),
                before.permissionIds(), before.identityUsers(), () -> {
                    var current = memberContext.lockWorkflowMember(requester);
                    require(current, rule.requestPermission());

                    // Another transaction with the same native membership/key may have completed
                    // while this one waited on the fence.
                    var existing = requests.lockByKey(key);
                    if (existing.isPresent()) {
                        var r = existing.get();
                        entityManager.refresh(r, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
                        if (!hash.equals(r.getProposalHash()))
                            throw error("APPROVAL_IDEMPOTENCY_CONFLICT", HttpStatus.CONFLICT);
                        if (!"APPLIED".equals(r.getStatus()))
                            return new Outcome(null, r.getRequestId(), r.getStatus());
                        try {
                            return new Outcome(
                                    resultType == Void.TYPE ? null : mapper.readValue(r.getResult(), resultType), null,
                                    null);
                        } catch (java.io.IOException ex) {
                            throw error("APPROVAL_RESULT_INVALID", HttpStatus.CONFLICT);
                        }
                    }
                    var prepared = handler.prepare(rule.type(), payload, current);
                    String evidence = evidence(prepared, current);
                    var row = new ApprovalRequest();
                    row.setRequestId(UUID.randomUUID().toString());
                    row.setRequestKey(key);
                    row.setMerchantId(current.merchantId());
                    row.setGroupId(groupScoped ? current.groupId() : null);
                    row.setStoreId(prepared.storeId());
                    row.setRequesterMembershipId(current.membershipId());
                    row.setRequesterUserId(current.subject());
                    row.setRequesterDomain(current.membershipDomain());
                    row.setRequesterContext(canonical.json(current));
                    row.setCommandType(rule.type());
                    row.setProposal(payload);
                    row.setProposalHash(hash);
                    row.setSourceEvidence(evidence);
                    row.setPolicyVersion("OWNER_PERMISSION_AUTO_MANUAL_V2_2026_11_25");
                    row.setRequestPermission(rule.requestPermission());
                    row.setApprovalPermission(rule.approvalPermission());
                    row.setCreatedAt(Instant.now());
                    if (!handler.requiresManualReview() && allowed(current, rule.approvalPermission())) {
                        row.setApprovalMode("AUTO_APPROVAL");
                        row.setApproverUserId(current.subject());
                        row.setApproverMembershipId(current.membershipId());
                        row.setApproverContext(canonical.json(current));
                        row.setDecisionRef(UUID.randomUUID().toString());
                        row.setDecision("APPROVE");
                        row.setStatus("APPROVED_PENDING_APPLY");
                        requests.saveAndFlush(row);
                        event(row, current, "AUTO_APPROVAL", row.getDecisionRef());
                        ApprovalExecutionScope.CURRENT.set(row);
                        try {
                            require(current, rule.requestPermission());
                            require(current, rule.approvalPermission());
                            if (!hash.equals(ApprovalCanonical.hash(canonical.args(arguments))))
                                throw error("APPROVAL_PROPOSAL_CHANGED", HttpStatus.CONFLICT);
                            Object result = immediate.apply();
                            row.setResult(canonical.json(result));
                            row.setStatus("APPLIED");
                            requests.saveAndFlush(row);
                            event(row, current, "APPLIED", hash);
                            return new Outcome(result, null, null);
                        } catch (RuntimeException ex) {
                            throw ex;
                        } catch (Throwable ex) {
                            throw new IllegalStateException("APPROVED_HANDLER_FAILED", ex);
                        } finally {
                            ApprovalExecutionScope.CURRENT.remove();
                        }
                    }
                    var eligible = candidates(row).stream()
                            .filter(a -> canReview(row, a)).toList();
                    if (eligible.isEmpty())
                        throw error("NO_ELIGIBLE_APPROVER", HttpStatus.UNPROCESSABLE_ENTITY);
                    row.setApprovalMode("MANUAL_APPROVAL");
                    row.setProcessDefinitionKey(definitionKey > 0 ? definitionKey : null);
                    boolean configured = definitionKey > 0 && requestTtl != null && !requestTtl.isNegative()
                            && !requestTtl.isZero();
                    row.setStatus(configured ? "PENDING_START" : "PENDING_CONFIGURATION");
                    if (configured)
                        row.setExpiresAt(Instant.now().plus(requestTtl));
                    requests.saveAndFlush(row);
                    event(row, current, "SUBMITTED", hash);
                    if (configured)
                        enqueue(row, "START");
                    return new Outcome(null, row.getRequestId(), row.getStatus());
                });
    }

    static boolean matches(ApprovalRequest request, CurrentActorContext actor) {
        return request.getGroupId() != null
                ? "GROUP".equals(actor.membershipScope()) && request.getGroupId().equals(actor.groupId())
                        && actor.merchantId() == null && actor.storeId() == null
                : request.getMerchantId() != null && request.getMerchantId().equals(actor.merchantId());
    }

    private static RuntimeException scopeDenied() {
        return error("APPROVAL_SCOPE_DENIED", HttpStatus.FORBIDDEN);
    }

    <T> T withinScope(String merchant, String group, List<String> stores, List<CurrentActorContext> actors,
            List<String> roles, List<String> permissions, List<String> identities, java.util.function.Supplier<T> action) {
        if (group == null) return fences.withinMany(merchant, stores, actors, roles, permissions, identities, action);
        if (merchant != null || !stores.isEmpty()) throw scopeDenied();
        return fences.withinGroup(group, actors, roles, permissions, identities, action);
    }

    <T> T withinRenewalRejection(ApprovalRequest request, CurrentActorContext requesterSnapshot,
            java.util.function.Supplier<T> action) {
        var requester = memberContext.resolveWorkflowMember(requesterSnapshot);
        CurrentActorContext reviewer;
        try {
            reviewer = memberContext.resolveWorkflowMember(mapper.readValue(request.getApproverContext(), CurrentActorContext.class));
        } catch (java.io.IOException | IllegalArgumentException ex) {
            throw scopeDenied();
        }
        if (!matches(request, requester) || !matches(request, reviewer)
                || !Objects.equals(request.getRequesterMembershipId(), requester.membershipId())
                || !Objects.equals(request.getRequesterUserId(), requester.subject())
                || !Objects.equals(request.getApproverMembershipId(), reviewer.membershipId())
                || !Objects.equals(request.getApproverUserId(), reviewer.subject())) throw scopeDenied();
        var storesToLock = request.getStoreId() == null ? List.<String>of() : List.of(request.getStoreId());
        return withinScope(request.getMerchantId(), request.getGroupId(), storesToLock, List.of(requester, reviewer),
                List.of(), List.of(), List.of(), action);
    }

    List<CurrentActorContext> candidates(ApprovalRequest request) {
        return request.getGroupId() == null ? memberContext.findWorkflowMembers(request.getMerchantId(), request.getStoreId())
                : memberContext.findGroupWorkflowMembers(request.getGroupId());
    }

    CurrentActorContext scoped(CurrentActorContext a, String store, String group) {
        if (group != null && (store != null || a == null || !group.equals(a.groupId()))) throw scopeDenied();
        var current = memberContext.refreshCurrentContext(a);
        var scoped = memberContext.initMemberContext(current.membershipDomain(), group == null ? current.merchantId() : null, store);
        if (!Objects.equals(current.membershipId(), scoped.membershipId())
                || !Objects.equals(current.workAssignmentId(), scoped.workAssignmentId())) {
            throw error("APPROVAL_SCOPE_DENIED", HttpStatus.FORBIDDEN);
        }
        return scoped;
    }

    boolean allowed(CurrentActorContext a, String permission) {
        // Quyền workflow có thể là danh sách any-of phân tách dấu phẩy
        // (vd STAFF_MANAGE,MEMBER_MANAGE của gia hạn kỳ làm việc); mã đơn
        // lẻ cũ giữ nguyên hành vi.
        if (permission == null) return false;
        for (String code : permission.split(",")) {
            if (!code.isBlank() && authorization.allowed(a, code.trim())) return true;
        }
        return false;
    }

    void require(CurrentActorContext a, String p) {
        if (!allowed(a, p))
            throw error("APPROVAL_AUTHORITY_DENIED", HttpStatus.FORBIDDEN);
    }

    String evidence(ApprovalCommandHandler.Prepared p, CurrentActorContext requester) {
        if (!Objects.equals(p.merchantId(), requester.merchantId())) {
            throw error("APPROVAL_SCOPE_DENIED", HttpStatus.FORBIDDEN);
        }
        Map<String, String> values = new TreeMap<>(p.resourceVersions());
        if (p.merchantId() == null) {
            if (!"GROUP".equals(requester.membershipScope()) || requester.groupId() == null
                    || !p.storeScopes().isEmpty() || p.storeId() != null) throw scopeDenied();
            values.put("groupId", requester.groupId());
        }
        values.put("requesterDomain", requester.membershipDomain().name());
        var current = memberContext.resolveWorkflowMember(requester);
        values.put("requesterVersion", Objects.toString(current.membershipVersion()));
        memberContext.findWorkflowWorking(current).ifPresent(work -> {
            values.put("requesterWorkingId", work.workingId());
            values.put("requesterWorkingVersion", Objects.toString(work.version()));
            values.put("requesterRoleId", work.roleId());
        });
        if (current.merchantAssignmentId() != null) {
            values.put("requesterAssignment", current.merchantAssignmentId());
            values.put("requesterAssignmentVersion", Objects.toString(current.merchantAssignmentVersion()));
        }
        if (current.storeAssignmentId() != null) {
            values.put("requesterStoreAssignment", current.storeAssignmentId());
            values.put("requesterStoreAssignmentVersion", Objects.toString(current.StoreAssignmentVersion()));
        }
        if (p.storeId() != null) {
            var store = stores.findStoreById(p.storeId()).filter(s -> s.status() == StoreStatus.ACTIVE)
                    .orElseThrow(() -> error("APPROVAL_SCOPE_DENIED", HttpStatus.FORBIDDEN));
            var binding = bindings.findActiveAssignmentByStoreId(p.storeId())
                    .filter(b -> p.merchantId().equals(b.merchantId()))
                    .orElseThrow(() -> error("APPROVAL_SCOPE_DENIED", HttpStatus.FORBIDDEN));
            // Không đóng băng Store.version vào bằng chứng: sửa metadata
            // Store không được làm đề xuất đang chờ duyệt/lời mời PENDING
            // bị stale. Chỉ đóng băng binding và trạng thái ACTIVE ở trên.
            values.put("binding", binding.assignmentId() + ":" + binding.merchantId() + ":" + binding.version());
        }
        return canonical.json(values);
    }

    void enqueue(ApprovalRequest r, String kind) {
        if (dispatch.findByRequestIdAndKind(r.getRequestId(), kind).isPresent())
            return;
        var d = new WorkflowDispatch();
        d.setDeliveryId(UUID.randomUUID().toString());
        d.setRequestId(r.getRequestId());
        d.setKind(kind);
        d.setStatus("READY");
        d.setCreatedAt(Instant.now());
        d.setNextAttempt(Instant.now());
        dispatch.save(d);
    }

    void event(ApprovalRequest r, CurrentActorContext actor, String type, String proof) {
        var e = new ApprovalEvent();
        e.setEventId(UUID.randomUUID().toString());
        e.setRequestId(r.getRequestId());
        e.setEventType(type);
        e.setActorUserId(actor.subject());
        e.setActorMembershipId(actor.membershipId());
        e.setEvidence(canonical
                .json(Map.of("actorDomain", actor.membershipDomain().name(), "proof", Objects.toString(proof, ""),
                        "policyVersion", r.getPolicyVersion(), "proposalHash", r.getProposalHash())));
        e.setOccurredAt(Instant.now());
        events.save(e);
        if ("APPLIED".equals(type) && Set.of("MERCHANT_INVITATION", "STORE_INVITATION", "GROUP_INVITATION").contains(r.getCommandType())) {
            if (r.getBoundResource() == null) throw error("APPROVED_INVITATION_RESOURCE_REQUIRED", HttpStatus.CONFLICT);
            invitationDelivery.getObject().enqueueApprovedInvitation(r.getCommandType(), r.getBoundResource());
        }
        if ("TASK_COMPLETION_VERIFIED".equals(type) && "REJECTED".equals(r.getStatus())) {
            if ("WORKING_RENEWAL".equals(r.getCommandType())) {
                try {
                    var snapshot = mapper.readValue(r.getApproverContext(), CurrentActorContext.class);
                    var reviewer = memberContext.resolveWorkflowMember(snapshot);
                    if (!matches(r, reviewer) || !Objects.equals(r.getApproverMembershipId(), reviewer.membershipId())
                            || !Objects.equals(r.getApproverUserId(), reviewer.subject()) || !canReview(r, reviewer)) {
                        throw scopeDenied();
                    }
                } catch (java.io.IOException | IllegalArgumentException ex) {
                    throw scopeDenied();
                }
            }
            var handler = registry.handler(r.getCommandType());
            if (r.isCorrectionRequested()) {
                handler.onReturnedForCorrection(r.getProposal(), r.getApproverMembershipId(), r.getDecisionReason());
            } else {
                handler.onRejected(r.getProposal(), r.getApproverMembershipId(), r.getDecisionReason());
            }
        }
        if (java.util.Set.of("SUBMITTED", "APPLIED", "TASK_COMPLETION_VERIFIED").contains(type))
            notifyTransition(r, type);
    }

    void withdrawNotice(String id) {
        notifications.withdrawSource(com.posadvance.platform.notification.api.NotificationApi.SourceKind.APPROVAL, id);
    }

    boolean withdrawn(ApprovalRequest request) {
        return registry.handler(request.getCommandType()).sourceWithdrawn(request.getProposal());
    }

    boolean canReview(ApprovalRequest request, CurrentActorContext actor) {
        if (!matches(request, actor) || !allowed(actor, request.getApprovalPermission())) return false;
        var handler = registry.handler(request.getCommandType());
        if (handler.sourceWithdrawn(request.getProposal())) return false;
        return actor.subject().equals(request.getRequesterUserId())
                ? actor.membershipId().equals(request.getRequesterMembershipId())
                        && handler.allowsRequesterReview(request.getProposal(), actor)
                : handler.eligibleReviewer(request.getProposal(), actor);
    }

    private void notifyTransition(ApprovalRequest r, String event) {
        var kind = com.posadvance.platform.notification.api.NotificationApi.SourceKind.APPROVAL;
        if ("SUBMITTED".equals(event)) {
            for (var a : candidates(r)) {
                if (!canReview(r, a))
                    continue;
                notifications.enqueue(new com.posadvance.platform.notification.api.NotificationApi.SendMailCommand(
                        new com.posadvance.platform.notification.api.NotificationApi.SourceReference(kind,
                                r.getRequestId(), "SUBMITTED"),
                        new com.posadvance.platform.notification.api.NotificationApi.RecipientReference(
                                com.posadvance.platform.notification.api.NotificationApi.RecipientKind.APPROVER,
                                a.membershipDomain() + ":" + a.membershipId()),
                        com.posadvance.platform.notification.api.MailContracts.TemplateKey.APPROVAL_REQUEST,
                        r.getMerchantId(), r.getStoreId(), r.getGroupId()));
            }
        } else if ("APPLIED".equals(event) || "REJECTED".equals(r.getStatus())) {
            var source = new com.posadvance.platform.notification.api.NotificationApi.SourceReference(kind,
                    r.getRequestId(), r.getStatus());
            var recipient = new com.posadvance.platform.notification.api.NotificationApi.RecipientReference(
                    com.posadvance.platform.notification.api.NotificationApi.RecipientKind.REQUESTER,
                    r.getRequesterDomain() + ":" + r.getRequesterMembershipId());
            var template = "REJECTED".equals(r.getStatus())
                    ? com.posadvance.platform.notification.api.MailContracts.TemplateKey.APPROVAL_REJECTED
                    : com.posadvance.platform.notification.api.MailContracts.TemplateKey.APPROVAL_RESULT;
            notifications.enqueue(new com.posadvance.platform.notification.api.NotificationApi.SendMailCommand(source,
                    recipient, template, r.getMerchantId(), r.getStoreId(), r.getGroupId()));
            if ("APPLIED".equals(r.getStatus())
                    && (r.getCommandType().startsWith("ROLE_") || r.getCommandType().startsWith("STORE_ROLE_")))
                notifications.enqueue(
                        new com.posadvance.platform.notification.api.NotificationApi.SendMailCommand(source, recipient,
                                com.posadvance.platform.notification.api.MailContracts.TemplateKey.ROLE_CHANGE_APPLIED,
                                r.getMerchantId(), r.getStoreId(), r.getGroupId()));
            if ("APPLIED".equals(r.getStatus()) && r.getCommandType().equals("STORE_ASSIGNMENT_REPLACE"))
                notifications.enqueue(new com.posadvance.platform.notification.api.NotificationApi.SendMailCommand(
                        source, recipient,
                        com.posadvance.platform.notification.api.MailContracts.TemplateKey.MEMBERSHIP_ASSIGNMENT_APPLIED,
                        r.getMerchantId(), r.getStoreId(), r.getGroupId()));
        }
    }

    static BusinessException error(String c, HttpStatus s) {
        return new BusinessException(c, s);
    }
}
