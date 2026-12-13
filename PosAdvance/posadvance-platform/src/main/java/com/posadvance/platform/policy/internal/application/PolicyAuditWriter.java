package com.posadvance.platform.policy.internal.application;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.policy.api.PolicyPermission;
import com.posadvance.platform.policy.internal.persistence.entity.PolicyAuditEvent;
import com.posadvance.platform.policy.internal.persistence.entity.PolicyDefinition;
import com.posadvance.platform.policy.internal.persistence.entity.PolicyAssignment;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.policy.internal.persistence.repository.*;
import com.posadvance.platform.policy.internal.trace.PolicyTraceAccess;
import com.posadvance.platform.policy.internal.trace.PolicyTracePrivacy;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

/** One mandatory, insert-only writer for governance and assignment workflows. */
@Component
@RequiredArgsConstructor
public class PolicyAuditWriter {
    private final PolicyAuditEventRepository audits;
    private final PolicyDefinitionRepository definitions;
    private final PolicyVersionRepository versions;
    private final PolicyVersionParameterRepository parameters;
    private final PolicyAssignmentRepository assignments;
    private final PolicyTraceAccess access;
    private final PolicyTracePrivacy privacy;
    private final PolicySnapshotHasher hasher;

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(UUID policyId, UUID versionId, UUID actorId, String event, String reason,
                       Map<String, Object> before, Map<String, Object> after) {
        record(policyId, versionId, null, actorId, event, reason, before, after);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(UUID policyId, UUID versionId, UUID actorId, String event, String reason) {
        record(policyId, versionId, null, actorId, event, reason, null, null);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(UUID policyId, UUID versionId, UUID assignmentId, UUID actorId, String event, String reason,
                       Map<String, Object> before, Map<String, Object> after) {
        if (policyId == null || (versionId == null && assignmentId == null)) {
            throw new BusinessException("INVALID_POLICY_AUDIT_TARGET", HttpStatus.BAD_REQUEST);
        }
        append(authority(policyId, actorId, event), versionId, assignmentId, event, reason, before, after);
        audits.flush();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordCreatedAssignments(List<PolicyAssignment> created, UUID actorId, String reason) {
        if (created == null || created.isEmpty()) throw new BusinessException("INVALID_POLICY_AUDIT_TARGET", HttpStatus.BAD_REQUEST);
        var authority = authority(created.get(0).getPolicyId(), actorId, "POLICY_ASSIGNMENT_CREATED");
        for (var assignment : created) {
            if (!authority.definition().getId().equals(assignment.getPolicyId())) {
                throw new BusinessException("INVALID_POLICY_AUDIT_TARGET", HttpStatus.BAD_REQUEST);
            }
            append(authority, null, assignment.getId(), "POLICY_ASSIGNMENT_CREATED", reason, null, null);
        }
        audits.flush();
    }

    private Authority authority(UUID policyId, UUID actorId, String event) {
        String permission = switch (event == null ? "" : event) {
            case "POLICY_CREATED", "POLICY_DRAFT_UPDATED", "POLICY_VERSION_DRAFT_CREATED", "POLICY_VERSION_SUBMITTED" -> PolicyPermission.POLICY_MANAGE;
            case "POLICY_SOURCE_REFERENCE_REGISTERED" -> PolicyPermission.POLICY_SOURCE_MANAGEMENT;
            case "POLICY_VERSION_APPROVED", "POLICY_VERSION_REJECTED" -> PolicyPermission.POLICY_APPROVE;
            case "POLICY_VERSION_PUBLISHED" -> PolicyPermission.POLICY_PUBLICATION;
            case "POLICY_ASSIGNMENT_CREATED", "POLICY_ASSIGNMENT_UPDATED", "POLICY_ASSIGNMENT_BINDING_CHANGED",
                    "POLICY_ASSIGNMENT_ENABLE", "POLICY_ASSIGNMENT_DISABLE", "POLICY_ASSIGNMENT_UNASSIGN" -> PolicyPermission.POLICY_ASSIGN;
            default -> throw new BusinessException("INVALID_POLICY_AUDIT_ACTION", HttpStatus.BAD_REQUEST);
        };
        var definition = definitions.findById(policyId).orElseThrow(() -> new BusinessException("POLICY_NOT_FOUND", HttpStatus.NOT_FOUND));
        var actor = access.requirePolicy(definition, permission);
        UUID trustedActor;
        try { trustedActor = UUID.fromString(actor.keycloakUserId()); }
        catch (IllegalArgumentException ex) { throw new BusinessException("INVALID_POLICY_AUDIT_ACTOR", HttpStatus.FORBIDDEN); }
        boolean membershipActor = actor.membershipId() != null && actor.membershipId().equals(Objects.toString(actorId, null));
        if (trustedActor == null || actorId == null || (!trustedActor.equals(actorId) && !membershipActor)) {
            throw new BusinessException("INVALID_POLICY_AUDIT_ACTOR", HttpStatus.FORBIDDEN);
        }
        return new Authority(definition, actor, trustedActor);
    }

    private void append(Authority authority, UUID versionId, UUID assignmentId, String event, String reason,
            Map<String, Object> before, Map<String, Object> after) {
        var definition = authority.definition();
        var actor = authority.actor();
        var trustedActor = authority.actorId();
        var policyId = definition.getId();
        Map<String, Object> metadata = privacy.metadata(after);
        metadata.put("ownerScope", definition.getOwnerScope().name());
        metadata.put("ownerId", definition.getOwnerId());
        metadata.put("merchantId", definition.getOwnerScope() == com.posadvance.platform.policy.api.enums.PolicyOwnerScope.MERCHANT
                ? definition.getOwnerId() : null);
        metadata.put("actorMembershipId", actor.membershipId());
        metadata.put("actorReferenceType", "KEYCLOAK_USER");
        if (versionId != null) {
            var version = versions.findById(versionId).filter(v -> policyId.equals(v.getPolicyId()))
                    .orElseThrow(() -> new BusinessException("POLICY_VERSION_NOT_FOUND", HttpStatus.NOT_FOUND));
            var rows = parameters.findByVersionIdOrderByParameterKeyAsc(versionId);
            metadata.put("computedContentHash", hasher.sha256(definition, version, rows));
            metadata.put("storedContentHash", version.getContentHash());
            metadata.put("status", version.getStatus().name());
            metadata.put("revision", version.getRevision());
            metadata.put("parameterKeys", rows.stream().map(p -> p.getParameterKey()).sorted().toList());
            metadata.put("basedOnSourceVersionId", version.getBasedOnSourceVersionId());
        }
        if (assignmentId != null) {
            var assignment = assignments.findById(assignmentId).filter(a -> policyId.equals(a.getPolicyId())
                    && a.getMerchantId().toString().equals(actor.merchantId()))
                    .orElseThrow(() -> new BusinessException("POLICY_ASSIGNMENT_NOT_FOUND", HttpStatus.NOT_FOUND));
            metadata.put("assignmentId", assignment.getId());
            metadata.put("targetScope", assignment.getTargetScope().name());
            metadata.put("targetStoreId", assignment.getTargetStoreId());
            metadata.put("bindingMode", assignment.getBindingMode().name());
            metadata.put("pinnedVersionId", assignment.getPinnedVersionId());
            metadata.put("status", assignment.getStatus().name());
            metadata.put("revision", assignment.getRevision());
            metadata.put("effectiveFrom", Objects.toString(assignment.getEffectiveFrom(), null));
            metadata.put("effectiveTo", Objects.toString(assignment.getEffectiveTo(), null));
            metadata.put("revokedAt", Objects.toString(assignment.getRevokedAt(), null));
            metadata.put("revokedBy", assignment.getRevokedBy());
        }
        // No exception swallowing, REQUIRES_NEW, or duplicate fallback insert. Caller owns atomic commit.
        audits.save(PolicyAuditEvent.builder().policyId(policyId).versionId(versionId).assignmentId(assignmentId)
                .actorId(trustedActor).eventType(event).reason(privacy.redact(reason))
                .beforeData(privacy.metadata(before)).afterData(metadata).build());
    }
    private record Authority(PolicyDefinition definition, CurrentActorContext actor, UUID actorId) { }
}
