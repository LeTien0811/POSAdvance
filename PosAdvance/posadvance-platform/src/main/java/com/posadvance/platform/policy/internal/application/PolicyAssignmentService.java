package com.posadvance.platform.policy.internal.application;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.policy.api.dto.*;
import com.posadvance.platform.policy.api.enums.*;
import com.posadvance.platform.policy.internal.persistence.entity.*;
import com.posadvance.platform.policy.internal.persistence.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.*;

/** PM-06 is the sole application writer of PolicyAssignment. */
@Service
@RequiredArgsConstructor
public class PolicyAssignmentService {
    private final PolicyAssignmentAccess access;
    private final PolicyAssignmentValidator validator;
    private final PolicyAssignmentRepository assignments;
    private final PolicyDefinitionRepository definitions;
    private final PolicyAuditWriter auditWriter;

    @Transactional
    public List<PolicyAssignmentResponse> create(UUID policyId, CreatePolicyAssignmentRequest request) {
        var actor = access.requireManager();
        requireRequest(request);
        UUID merchant = UUID.fromString(actor.merchantId());
        var definition = definition(policyId, merchant, true);
        access.requireManager();
        var stores = validateCreate(definition, merchant, request);
        List<PolicyAssignment> created = new ArrayList<>();
        for (UUID store : stores) {
            created.add(PolicyAssignment.builder().policyId(policyId).merchantId(merchant)
                    .targetScope(request.targetScope()).targetStoreId(store).bindingMode(request.bindingMode())
                    .pinnedVersionId(request.pinnedVersionId()).status(PolicyAssignmentStatus.ENABLED)
                    .effectiveFrom(request.effectiveFrom()).effectiveTo(request.effectiveTo())
                    .createdBy(UUID.fromString(actor.membershipId())).build());
        }
        assignments.saveAllAndFlush(created);
        auditWriter.recordCreatedAssignments(created, UUID.fromString(actor.membershipId()), request.reason());
        return created.stream().map(this::response).toList();
    }

    @Transactional(readOnly = true)
    public PolicyAssignmentResponse get(UUID id) {
        var actor = access.requireManager();
        UUID merchant = UUID.fromString(actor.merchantId());
        var assignment = assignments.findByIdAndMerchantId(id, merchant).orElseThrow(this::notFound);
        definition(assignment.getPolicyId(), merchant, false);
        return response(assignment);
    }

    @Transactional(readOnly = true)
    public Page<PolicyAssignmentResponse> list(UUID policyId, PolicyTargetScope scope, UUID storeId,
            PolicyAssignmentStatus status, PolicyBindingMode mode, Boolean revoked, Pageable pageable) {
        var actor = access.requireManager();
        UUID merchant = UUID.fromString(actor.merchantId());
        if (policyId != null) definition(policyId, merchant, false);
        if (storeId != null) validator.targets(merchant, PolicyTargetScope.STORE, List.of(storeId));
        if (pageable == null || pageable.isUnpaged() || pageable.getPageSize() > 200) {
            throw new BusinessException("INVALID_PAGINATION", HttpStatus.BAD_REQUEST);
        }
        Set<String> sorts = Set.of("id", "createdAt", "updatedAt", "effectiveFrom", "effectiveTo", "revision", "status");
        for (var sort : pageable.getSort()) {
            if (!sorts.contains(sort.getProperty())) throw new BusinessException("INVALID_SORT", HttpStatus.BAD_REQUEST);
        }
        Specification<PolicyAssignment> filter = (root, query, cb) -> {
            var predicates = new ArrayList<jakarta.persistence.criteria.Predicate>();
            predicates.add(cb.equal(root.get("merchantId"), merchant));
            if (policyId != null) predicates.add(cb.equal(root.get("policyId"), policyId));
            if (scope != null) predicates.add(cb.equal(root.get("targetScope"), scope));
            if (storeId != null) predicates.add(cb.equal(root.get("targetStoreId"), storeId));
            if (status != null) predicates.add(cb.equal(root.get("status"), status));
            if (mode != null) predicates.add(cb.equal(root.get("bindingMode"), mode));
            if (revoked != null) predicates.add(revoked ? cb.isNotNull(root.get("revokedAt")) : cb.isNull(root.get("revokedAt")));
            // Do not leak a System/foreign policy assigned to this merchant by legacy/manual data.
            var owned = query.subquery(UUID.class);
            var policy = owned.from(PolicyDefinition.class);
            owned.select(policy.get("id")).where(cb.equal(policy.get("id"), root.get("policyId")),
                    cb.equal(policy.get("ownerScope"), PolicyOwnerScope.MERCHANT), cb.equal(policy.get("ownerId"), merchant));
            predicates.add(cb.exists(owned));
            return cb.and(predicates.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
        var sort = pageable.getSort();
        if (sort.getOrderFor("id") == null) sort = sort.and(Sort.by("id"));
        return assignments.findAll(filter,
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), sort)).map(this::response);
    }

    @Transactional
    public PolicyAssignmentResponse update(UUID id, UpdatePolicyAssignmentRequest request) {
        if (request == null) invalidRequest();
        var actor = access.requireManager();
        var assignment = locked(id, actor, request.expectedRevision(), request.reason());
        var before = snapshot(assignment);
        validator.window(request.effectiveFrom(), request.effectiveTo());
        assignment.setEffectiveFrom(request.effectiveFrom());
        assignment.setEffectiveTo(request.effectiveTo());
        validateExisting(assignment);
        return persist(assignment, actor, "POLICY_ASSIGNMENT_UPDATED", request.reason(), before);
    }

    @Transactional
    public PolicyAssignmentResponse changeBinding(UUID id, ChangePolicyAssignmentBindingRequest request) {
        if (request == null) invalidRequest();
        var actor = access.requireManager();
        var assignment = locked(id, actor, request.expectedRevision(), request.reason());
        var before = snapshot(assignment);
        assignment.setBindingMode(request.bindingMode());
        assignment.setPinnedVersionId(request.pinnedVersionId());
        validateExisting(assignment);
        return persist(assignment, actor, "POLICY_ASSIGNMENT_BINDING_CHANGED", request.reason(), before);
    }

    @Transactional
    public PolicyAssignmentResponse enable(UUID id, PolicyAssignmentActionRequest request) {
        return action(id, request, "ENABLE");
    }

    @Transactional
    public PolicyAssignmentResponse disable(UUID id, PolicyAssignmentActionRequest request) {
        return action(id, request, "DISABLE");
    }

    @Transactional
    public PolicyAssignmentResponse unassign(UUID id, PolicyAssignmentActionRequest request) {
        return action(id, request, "UNASSIGN");
    }

    @Transactional(readOnly = true)
    public PolicyDistributionPreviewResponse preview(UUID policyId, CreatePolicyAssignmentRequest request) {
        var actor = access.requireManager();
        requireRequest(request);
        UUID merchant = UUID.fromString(actor.merchantId());
        var definition = definition(policyId, merchant, false);
        var stores = validator.targets(merchant, request.targetScope(), request.targetStoreIds());
        validator.reason(request.reason());
        List<String> warnings = new ArrayList<>();
        var versions = validator.binding(definition, request.bindingMode(), request.pinnedVersionId(),
                request.effectiveFrom(), request.effectiveTo(), warnings);
        validator.noOverlap(policyId, merchant, request.targetScope(), stores,
                request.effectiveFrom(), request.effectiveTo(), null);
        warnings.add("PREFLIGHT_ONLY: validation must be repeated when saving; no lock reservation");
        warnings.add("SYSTEM mandatory rules remain independently enforced by the future resolver");
        return new PolicyDistributionPreviewResponse(policyId, "VALID", "NOT_AVAILABLE", stores.size(), versions,
                List.of("TARGETS_VALID", "VERSION_WINDOW_VALID", "NO_DUPLICATE_TARGET_WINDOW"),
                warnings.stream().distinct().toList());
    }

    private PolicyAssignmentResponse action(UUID id, PolicyAssignmentActionRequest request, String action) {
        if (request == null) invalidRequest();
        var actor = access.requireManager();
        var assignment = locked(id, actor, request.expectedRevision(), request.reason());
        var before = snapshot(assignment);
        if ("UNASSIGN".equals(action)) {
            assignment.setStatus(PolicyAssignmentStatus.DISABLED);
            assignment.setRevokedAt(Instant.now());
            assignment.setRevokedBy(UUID.fromString(actor.membershipId()));
        } else {
            var next = "ENABLE".equals(action) ? PolicyAssignmentStatus.ENABLED : PolicyAssignmentStatus.DISABLED;
            if (assignment.getStatus() == next) throw new BusinessException("INVALID_ASSIGNMENT_STATE", HttpStatus.CONFLICT);
            if (next == PolicyAssignmentStatus.ENABLED) validateExisting(assignment);
            assignment.setStatus(next);
        }
        return persist(assignment, actor, "POLICY_ASSIGNMENT_" + action, request.reason(), before);
    }

    private List<UUID> validateCreate(PolicyDefinition definition, UUID merchant, CreatePolicyAssignmentRequest request) {
        validator.reason(request.reason());
        var stores = validator.targets(merchant, request.targetScope(), request.targetStoreIds());
        validator.binding(definition, request.bindingMode(), request.pinnedVersionId(),
                request.effectiveFrom(), request.effectiveTo(), new ArrayList<>());
        validator.noOverlap(definition.getId(), merchant, request.targetScope(), stores,
                request.effectiveFrom(), request.effectiveTo(), null);
        return stores;
    }

    private void validateExisting(PolicyAssignment assignment) {
        var definition = definition(assignment.getPolicyId(), assignment.getMerchantId(), false);
        List<UUID> stores = validator.targets(assignment.getMerchantId(), assignment.getTargetScope(),
                assignment.getTargetStoreId() == null ? List.of() : List.of(assignment.getTargetStoreId()));
        validator.binding(definition, assignment.getBindingMode(), assignment.getPinnedVersionId(),
                assignment.getEffectiveFrom(), assignment.getEffectiveTo(), new ArrayList<>());
        validator.noOverlap(assignment.getPolicyId(), assignment.getMerchantId(), assignment.getTargetScope(),
                stores, assignment.getEffectiveFrom(), assignment.getEffectiveTo(), assignment.getId());
    }

    private PolicyAssignment locked(UUID id, CurrentActorContext actor, Long revision, String reason) {
        validator.reason(reason);
        if (revision == null || revision < 0) throw new BusinessException("CONFLICT_ASSIGNMENT_REVISION", HttpStatus.CONFLICT);
        UUID merchant = UUID.fromString(actor.merchantId());
        // Scalar lookup avoids caching a stale entity before waiting on the parent lock.
        UUID policyId = assignments.findPolicyIdForMerchant(id, merchant).orElseThrow(this::notFound);
        definition(policyId, merchant, true); // common lock order with PM-07 publication
        PolicyAssignment assignment = assignments.findForUpdate(id, merchant).orElseThrow(this::notFound);
        access.requireManager(); // re-evaluate after any lock wait
        validator.targets(merchant, assignment.getTargetScope(), assignment.getTargetStoreId() == null
                ? List.of() : List.of(assignment.getTargetStoreId()));
        if (assignment.getRevokedAt() != null) throw new BusinessException("INVALID_ASSIGNMENT_STATE: revoked", HttpStatus.CONFLICT);
        if (assignment.getRevision() != revision) throw new BusinessException("CONFLICT_ASSIGNMENT_REVISION", HttpStatus.CONFLICT);
        return assignment;
    }

    private PolicyDefinition definition(UUID id, UUID merchant, boolean lock) {
        if (id == null) invalidRequest();
        PolicyDefinition definition = (lock ? definitions.findByIdWithLock(id) : definitions.findById(id))
                .orElseThrow(() -> new BusinessException("POLICY_NOT_FOUND", HttpStatus.NOT_FOUND));
        validator.ownership(definition, merchant);
        return definition;
    }

    private PolicyAssignmentResponse persist(PolicyAssignment assignment, CurrentActorContext actor,
            String event, String reason, Map<String, Object> before) {
        assignment.setUpdatedBy(UUID.fromString(actor.membershipId()));
        assignment.setUpdatedAt(Instant.now()); // metadata-only commands also advance @Version
        assignments.saveAndFlush(assignment);
        audit(assignment, actor, event, reason, before);
        return response(assignment);
    }

    private void audit(PolicyAssignment assignment, CurrentActorContext actor, String event, String reason,
                       Map<String, Object> before) {
        auditWriter.record(assignment.getPolicyId(), null, assignment.getId(), UUID.fromString(actor.membershipId()),
                event, reason, before, snapshot(assignment));
    }

    private Map<String, Object> snapshot(PolicyAssignment a) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("assignmentId", a.getId()); data.put("policyId", a.getPolicyId());
        data.put("merchantId", a.getMerchantId()); data.put("targetScope", a.getTargetScope());
        data.put("targetStoreId", a.getTargetStoreId()); data.put("bindingMode", a.getBindingMode());
        data.put("pinnedVersionId", a.getPinnedVersionId()); data.put("status", a.getStatus());
        data.put("effectiveFrom", Objects.toString(a.getEffectiveFrom(), null));
        data.put("effectiveTo", Objects.toString(a.getEffectiveTo(), null)); data.put("revision", a.getRevision());
        data.put("revokedBy", a.getRevokedBy()); data.put("revokedAt", Objects.toString(a.getRevokedAt(), null));
        return data;
    }

    private PolicyAssignmentResponse response(PolicyAssignment a) {
        return new PolicyAssignmentResponse(a.getId(), a.getPolicyId(), a.getMerchantId(), a.getTargetScope(),
                a.getTargetStoreId(), a.getBindingMode(), a.getPinnedVersionId(), a.getStatus(),
                a.getEffectiveFrom(), a.getEffectiveTo(), a.getRevision(), a.getCreatedBy(), a.getCreatedAt(),
                a.getUpdatedBy(), a.getUpdatedAt(), a.getRevokedBy(), a.getRevokedAt());
    }

    private void requireRequest(CreatePolicyAssignmentRequest request) {
        if (request == null) invalidRequest();
    }

    private void invalidRequest() {
        throw new BusinessException("INVALID_ASSIGNMENT_REQUEST", HttpStatus.BAD_REQUEST);
    }

    private BusinessException notFound() {
        return new BusinessException("POLICY_ASSIGNMENT_NOT_FOUND", HttpStatus.NOT_FOUND);
    }
}
