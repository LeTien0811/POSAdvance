package com.posadvance.platform.policy.internal.governance;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.policy.api.*;
import com.posadvance.platform.policy.api.dto.*;
import com.posadvance.platform.policy.api.dto.PolicyGovernanceModels.*;
import com.posadvance.platform.policy.api.enums.*;
import com.posadvance.platform.policy.internal.persistence.entity.*;
import com.posadvance.platform.policy.internal.persistence.repository.*;
import com.posadvance.platform.policy.internal.resolution.PolicyContextResolutionService;
import com.posadvance.platform.policy.internal.simulation.PolicySimulationService;
import com.posadvance.platform.policy.internal.trace.PolicyTraceAccess;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.time.Instant;
import java.util.*;

/** Read-only impact and controlled transition PLANNING. No alternate lifecycle state machine. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, propagation = Propagation.REQUIRES_NEW, isolation = Isolation.REPEATABLE_READ)
public class PolicyGovernanceService implements PolicyGovernanceApi {
    private final PolicyTraceAccess access;
    private final PolicyDefinitionRepository definitions;
    private final PolicyVersionRepository versions;
    private final PolicyAssignmentRepository assignments;
    private final PolicyApprovalHistoryRepository approvals;
    private final PolicyContextResolutionService resolver;
    private final PolicySimulationService simulation;
    private final PolicyTraceabilityApi traceability;

    @Override
    public ConsumerImpact listConsumers(ConsumerQuery q) {
        if (q == null || q.effectiveAt() == null) throw invalid();
        if ((q.currency() != null && (q.currency().isBlank() || q.currency().length() > 16))
                || (q.unit() != null && (q.unit().isBlank() || q.unit().length() > 32))) throw invalid();
        var d = owned(q.policyId(), PolicyPermission.POLICY_IMPACT_ANALYSIS);
        if (q.versionId() != null) version(q.policyId(), q.versionId());
        var actor = access.requireMerchant(PolicyPermission.POLICY_IMPACT_ANALYSIS);
        access.requireStore(actor, q.storeId());
        var page = paging(q.page(), q.size());
        if (q.historicalDomain() != null && (q.historicalDomain().isBlank() || q.historicalDomain().length() > 64
                || q.versionId() == null)) throw invalid();
        UUID merchant = UUID.fromString(actor.merchantId());
        Specification<PolicyAssignment> scope = (root, query, cb) -> {
            List<jakarta.persistence.criteria.Predicate> filters = new ArrayList<>();
            filters.add(cb.equal(root.get("policyId"), d.getId()));
            filters.add(cb.equal(root.get("merchantId"), merchant));
            filters.add(cb.isNull(root.get("revokedAt")));
            filters.add(q.storeId() == null ? cb.equal(root.get("targetScope"), PolicyTargetScope.MERCHANT)
                    : cb.or(cb.equal(root.get("targetScope"), PolicyTargetScope.MERCHANT), cb.and(
                            cb.equal(root.get("targetScope"), PolicyTargetScope.STORE), cb.equal(root.get("targetStoreId"), q.storeId()))));
            if (q.versionId() != null) filters.add(cb.or(cb.equal(root.get("bindingMode"), PolicyBindingMode.FOLLOW_PUBLISHED),
                    cb.and(cb.equal(root.get("bindingMode"), PolicyBindingMode.PINNED_VERSION), cb.equal(root.get("pinnedVersionId"), q.versionId()))));
            if (q.activeOnly()) {
                filters.add(cb.equal(root.get("status"), PolicyAssignmentStatus.ENABLED));
                filters.add(cb.or(cb.isNull(root.get("effectiveFrom")), cb.lessThanOrEqualTo(root.<Instant>get("effectiveFrom"), q.effectiveAt())));
                filters.add(cb.or(cb.isNull(root.get("effectiveTo")), cb.greaterThan(root.<Instant>get("effectiveTo"), q.effectiveAt())));
            }
            return cb.and(filters.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
        var result = assignments.findAll(scope, page);
        var pinnedIds = result.stream().filter(a -> a.getPinnedVersionId() != null)
                .map(PolicyAssignment::getPinnedVersionId).distinct().toList();
        var scopedPins = scopedPins(d.getId(), pinnedIds);
        // Explicit management context only; missing currency/UOM is never silently defaulted.
        var current = resolver.resolveInManagementReadSnapshot(new PolicyResolutionRequest(Set.of(d.getRuleTypeCode()),
                null, null, "POLICY_CONSUMER_IMPACT", merchant, q.storeId(), null, q.effectiveAt(), q.currency(), q.unit(),
                PolicyResolutionMode.LIVE, Set.of(), Set.of()));
        var rows = result.map(a -> consumer(a, q, current, scopedPins));
        PolicyAffectedConsumersResponse historical = null;
        List<String> warnings = new ArrayList<>(List.of("ASSIGNMENT_COUNT_IS_NOT_STORE_COUNT", "REQUESTED_CONTEXT_ONLY",
                "MERCHANT_WIDE_STORE_EXPANSION_NOT_PERFORMED", "SYSTEM_MANIFEST_COMPLETENESS_NOT_ASSERTED"));
        if (q.historicalDomain() != null) {
            // The existing domain port cannot filter its COUNT to a requested Store. Never post-filter a page/count.
            historical = q.storeId() == null
                    ? traceability.findAffectedConsumers(q.policyId(), q.versionId(), q.historicalDomain(), q.page(), q.size())
                    : new PolicyAffectedConsumersResponse("NOT_AVAILABLE", "HISTORICAL_STORE_SCOPE_FILTER_NOT_SUPPORTED",
                            List.of(), null, q.page(), q.size());
            if (!"AVAILABLE".equals(historical.availability())) warnings.add("HISTORICAL_CONSUMER_LOOKUP_NOT_AVAILABLE");
            warnings.add("HISTORICAL_DOMAIN_SOURCE_HAS_INDEPENDENT_READ_TRANSACTION");
        }
        return new ConsumerImpact(d.getId(), q.versionId(), q.storeId(), q.effectiveAt(), rows, null,
                current.resolutionStatus(), current.diagnostics(), historical, warnings);
    }

    private AssignmentConsumer consumer(PolicyAssignment a, ConsumerQuery q, PolicyResolutionResponse current, Set<UUID> scopedPins) {
        var selected = current.resolvedPolicies().stream().filter(s -> a.getId().equals(s.assignmentLineage().assignmentId())).toList();
        boolean pinScopeVerified = a.getPinnedVersionId() == null || scopedPins.contains(a.getPinnedVersionId());
        String status;
        if (!pinScopeVerified) status = "PINNED_VERSION_SCOPE_UNVERIFIED";
        else if (a.getStatus() != PolicyAssignmentStatus.ENABLED) status = "DISABLED";
        else if ((a.getEffectiveFrom() != null && q.effectiveAt().isBefore(a.getEffectiveFrom()))
                || (a.getEffectiveTo() != null && !q.effectiveAt().isBefore(a.getEffectiveTo()))) status = "OUTSIDE_ASSIGNMENT_WINDOW";
        else if (current.resolutionStatus() == PolicyResolutionStatus.UNRESOLVED || selected.size() > 1) status = "RUNTIME_ELIGIBILITY_UNRESOLVED";
        else if (selected.isEmpty()) status = "NOT_SELECTED_IN_REQUESTED_CONTEXT";
        else if (q.versionId() != null && !q.versionId().equals(selected.getFirst().versionId())) status = "FOLLOW_USES_ANOTHER_VERSION_AT_REQUESTED_TIME";
        else status = "SELECTED_IN_REQUESTED_CONTEXT";
        return new AssignmentConsumer(a.getId(), a.getRevision(), a.getMerchantId(), a.getTargetScope(), a.getTargetStoreId(),
                a.getBindingMode(), pinScopeVerified ? a.getPinnedVersionId() : null, a.getStatus(), a.getEffectiveFrom(), a.getEffectiveTo(),
                pinScopeVerified && selected.size() == 1 ? selected.getFirst().versionId() : null, status);
    }

    @Override
    public ImpactResponse previewImpact(ImpactRequest q) {
        if (q == null || q.action() == null) throw invalid();
        owned(q.policyId(), PolicyPermission.POLICY_IMPACT_ANALYSIS);
        var source = version(q.policyId(), q.sourceVersionId());
        var consumers = listConsumers(new ConsumerQuery(q.policyId(), q.sourceVersionId(), q.storeId(), q.effectiveAt(),
                q.activeOnly(), q.historicalDomain(), q.page(), q.size(), q.currency(), q.unit()));
        List<String> blockers = new ArrayList<>();
        List<String> warnings = new ArrayList<>(List.of("NO_LIFECYCLE_OR_ASSIGNMENT_CHANGE_APPLIED", "RUNTIME_INVALIDATION_NOT_VERIFIED"));
        PolicyPublishImpactResponse preview = null;
        boolean matches = false;
        if (q.action() == ImpactAction.PUBLISH_CANDIDATE) {
            if (source.getStatus() != PolicyLifecycleStatus.PUBLISHED) blockers.add("SOURCE_VERSION_NOT_PUBLISHED");
            var request = copyPreview(q.publishPreview());
            var comparison = request.comparison();
            if (!q.policyId().equals(comparison.getPolicyId()) || !Objects.equals(q.storeId(), comparison.getStoreId())
                    || !Objects.equals(q.effectiveAt(), comparison.getEffectiveAt()) || !Objects.equals(q.currency(), comparison.getCurrency())
                    || !Objects.equals(q.unit(), comparison.getUnit())) throw invalid();
            preview = scopedPreview(q.policyId(), request);
            matches = q.sourceVersionId().equals(preview.comparison().getCurrentVersionId());
            if (!matches) blockers.add("SOURCE_VERSION_IS_NOT_CURRENT_BEHAVIORAL_COMPARISON");
            if (!"SIMULATED_PREVIEW".equals(preview.status())) blockers.add("POLICY_IMPACT_UNRESOLVED");
        } else if (q.action() == ImpactAction.SUSPEND_VERSION) {
            blockers.addAll(suspensionBlockers());
        } else if (q.action() == ImpactAction.RETIRE_VERSION) {
            blockers.addAll(retirementBlockers(source));
        } else {
            if (source.getEffectiveTo() == null) blockers.add("SOURCE_IS_NOT_TEMPORARY");
            if (source.getStatus() != PolicyLifecycleStatus.PUBLISHED) blockers.add("SOURCE_VERSION_NOT_PUBLISHED");
            if (source.getEffectiveTo() != null && q.effectiveAt().isBefore(source.getEffectiveTo())) warnings.add("REQUESTED_TIME_PRECEDES_NATURAL_EXPIRY");
            warnings.add("NATURAL_EXPIRY_IS_NOT_SUSPENSION_OR_RETIREMENT");
            warnings.add("NO_COUNTERFACTUAL_BEHAVIORAL_SIMULATION_AVAILABLE_FOR_REMOVAL");
        }
        if (consumers.resolutionStatus() == PolicyResolutionStatus.UNRESOLVED) warnings.add("CONSUMER_RUNTIME_ELIGIBILITY_UNRESOLVED");
        return new ImpactResponse(blockers.isEmpty() ? "PREVIEW_AVAILABLE" : "PREVIEW_WITH_BLOCKERS", true, q.action(),
                reference(source), consumers, preview, matches, blockers, warnings);
    }

    @Override
    public ReplacementPlan scheduleReplacement(ReplacementRequest q) {
        if (q == null || q.expectedSourceRevision() == null || q.expectedCandidateRevision() == null
                || q.expectedSourceRevision() < 0 || q.expectedCandidateRevision() < 0 || q.expectedCandidateContentHash() == null
                || !q.expectedCandidateContentHash().matches("sha256:[a-f0-9]{64}")) throw invalid();
        owned(q.policyId(), PolicyPermission.POLICY_LIFECYCLE_MANAGEMENT);
        var source = version(q.policyId(), q.sourceVersionId());
        var candidate = version(q.policyId(), q.candidateVersionId());
        if (source.getId().equals(candidate.getId())) throw invalid();
        if (source.getRevision() != q.expectedSourceRevision() || candidate.getRevision() != q.expectedCandidateRevision())
            throw new BusinessException("CONFLICT_VERSION_REVISION", HttpStatus.CONFLICT);
        var request = copyPreview(q.preview());
        if (!q.policyId().equals(request.comparison().getPolicyId())
                || !q.candidateVersionId().equals(request.comparison().getCandidateVersionId())) throw invalid();
        var preview = scopedPreview(q.policyId(), request);
        List<String> blockers = new ArrayList<>();
        List<String> warnings = new ArrayList<>(List.of("PLAN_ONLY_NO_PERSISTED_SCHEDULE", "PINNED_VERSION_REQUIRES_SEPARATE_PM06_REBIND",
                "RUNTIME_INVALIDATION_NOT_VERIFIED", "REVALIDATE_EVERY_GUARD_AT_ACTUAL_PUBLICATION"));
        if (source.getStatus() != PolicyLifecycleStatus.PUBLISHED) blockers.add("SOURCE_VERSION_NOT_PUBLISHED");
        if (candidate.getStatus() != PolicyLifecycleStatus.APPROVED) blockers.add("APPROVAL_REQUIRED");
        if (candidate.getEffectiveTo() == null) blockers.add("PERMANENT_BASELINE_REPLACEMENT_NOT_DEFINED");
        if (!preview.schedule().isValid()) blockers.add("POLICY_REPLACEMENT_CONFLICT");
        var evidence = preview.comparison().getCandidateEvidence();
        if (evidence == null || !q.expectedCandidateContentHash().equals(evidence.computedContentHash())
                || !q.expectedCandidateContentHash().equals(candidate.getContentHash())) blockers.add("CONTENT_HASH_MISMATCH");
        var history = approvals.findByVersionId(candidate.getId(), PageRequest.of(0, 2,
                Sort.by(Sort.Order.desc("decidedAt"), Sort.Order.desc("id"))));
        if (history.isEmpty() || history.getContent().getFirst().getDecision() != PolicyApprovalDecision.APPROVED
                || !q.expectedCandidateContentHash().equals(history.getContent().getFirst().getApprovedContentHash()))
            blockers.add("APPROVED_HASH_MISMATCH");
        if (history.getNumberOfElements() > 1 && Objects.equals(history.getContent().getFirst().getDecidedAt(), history.getContent().get(1).getDecidedAt()))
            blockers.add("AMBIGUOUS_APPROVAL_EVIDENCE");
        if (!"SIMULATED_PREVIEW".equals(preview.status())) blockers.add("POLICY_IMPACT_UNRESOLVED");
        if (!source.getId().equals(preview.comparison().getCurrentVersionId())) warnings.add("SOURCE_VERSION_NOT_CURRENT_AT_SAMPLE_TIME");
        // PM-10 explicitly cannot prove full-window hierarchy or independent mandatory manifest completeness.
        blockers.add("FULL_WINDOW_MANDATORY_SAFETY_NOT_PROVEN");
        return new ReplacementPlan("PLANNING_COMPLETE_EXECUTION_BLOCKED", "PLAN_ONLY", false, reference(source), reference(candidate),
                preview, blockers.stream().distinct().sorted().toList(), List.of("PM03_APPROVAL_WITH_EXACT_CONTENT_HASH",
                        "REVIEW_FULL_WINDOW_MANDATORY_SAFETY", "PM07_PUBLICATION_WITH_FRESH_REVISION_HASH_AND_AUTHORIZATION",
                        "PM06_EXPLICIT_REBIND_ONLY_IF_PINNED_CHANGE_IS_APPROVED"), warnings);
    }

    @Override
    public Page<PolicyAuditEntryResponse> viewChangeHistory(PolicyAuditTrailQuery q) {
        if (q == null) throw invalid();
        owned(q.policyId(), PolicyPermission.POLICY_AUDIT);
        return traceability.getPolicyAuditTrail(q);
    }

    @Override
    public VersionControlReadiness getVersionControlReadiness(UUID policyId, UUID versionId) {
        owned(policyId, PolicyPermission.POLICY_LIFECYCLE_MANAGEMENT);
        var v = version(policyId, versionId);
        return new VersionControlReadiness(reference(v), false, false, false, suspensionBlockers(), retirementBlockers(v),
                List.of("RETIRED_ENUM_IS_NOT_A_RETIREMENT_WORKFLOW", "NO_COMMAND_OR_STATE_CHANGE_EXECUTED"));
    }

    private List<String> suspensionBlockers() {
        return List.of("SUSPENSION_LIFECYCLE_NOT_DEFINED", "EMERGENCY_PERMISSION_NOT_DEFINED", "SUSPENSION_PERSISTENCE_NOT_DEFINED",
                "SUSPENSION_RUNTIME_EXCLUSION_NOT_DEFINED", "SUSPENSION_RESUME_AND_FALLBACK_NOT_DEFINED",
                "IN_FLIGHT_SNAPSHOT_REVOCATION_NOT_DEFINED", "RUNTIME_INVALIDATION_NOT_VERIFIED");
    }
    private List<String> retirementBlockers(PolicyVersion v) {
        var codes = new ArrayList<>(List.of("RETIRE_PERMISSION_NOT_DEFINED", "RETIRE_TRANSITION_AND_FALLBACK_NOT_DEFINED",
                "RETIRE_AUDIT_ACTION_NOT_DEFINED", "MANDATORY_AND_PINNED_RETIRE_SAFETY_NOT_DEFINED", "RUNTIME_INVALIDATION_NOT_VERIFIED"));
        if (v.getEffectiveTo() == null) codes.add("PERMANENT_BASELINE_REPLACEMENT_NOT_DEFINED");
        return List.copyOf(codes);
    }

    private PolicyDefinition owned(UUID id, String permission) {
        var actor = access.requireMerchant(permission);
        if (id == null) throw invalid();
        return definitions.findById(id).filter(d -> d.getOwnerScope() == PolicyOwnerScope.MERCHANT
                && UUID.fromString(actor.merchantId()).equals(d.getOwnerId())).orElseThrow(this::missing);
    }
    private PolicyVersion version(UUID policyId, UUID versionId) {
        if (versionId == null) throw invalid();
        return versions.findById(versionId).filter(v -> policyId.equals(v.getPolicyId())).orElseThrow(this::missing);
    }
    private VersionReference reference(PolicyVersion v) {
        return new VersionReference(v.getPolicyId(), v.getId(), v.getVersionNo(), v.getRevision(), v.getStatus(), v.getContentHash(),
                v.getParameterSchemaVersion(), v.getFormulaCode(), v.getFormulaVersion(), v.getEffectiveFrom(), v.getEffectiveTo());
    }
    private Pageable paging(int page, int size) {
        if (page < 0 || size < 1 || size > 200 || (long) page * size > 100000) throw invalid();
        return PageRequest.of(page, size, Sort.by("id"));
    }
    private PolicyPublishImpactRequest copyPreview(PolicyPublishImpactRequest request) {
        if (request == null || request.comparison() == null) throw invalid();
        var c = request.comparison();
        return new PolicyPublishImpactRequest(PolicyComparisonRequest.builder().policyId(c.getPolicyId())
                .candidateVersionId(c.getCandidateVersionId()).merchantId(c.getMerchantId()).storeId(c.getStoreId())
                .effectiveAt(c.getEffectiveAt()).domainOperation(c.getDomainOperation()).currency(c.getCurrency()).unit(c.getUnit())
                .scale(c.getScale()).roundingMode(c.getRoundingMode()).sampleRuntimeFacts(c.getSampleRuntimeFacts()).purpose(c.getPurpose()).build(),
                request.page(), request.size());
    }

    private Set<UUID> scopedPins(UUID policyId, Collection<UUID> ids) {
        if (ids.isEmpty()) return Set.of();
        Set<UUID> safe = new HashSet<>();
        versions.findAllById(ids).stream().filter(v -> policyId.equals(v.getPolicyId())).map(PolicyVersion::getId).forEach(safe::add);
        return safe;
    }

    /** Existing assignment rows are not proof that a pinned version belongs to this Policy. */
    private PolicyPublishImpactResponse scopedPreview(UUID policyId, PolicyPublishImpactRequest request) {
        var raw = simulation.previewInManagementReadSnapshot(request);
        var pins = raw.assignments().stream().map(PolicyPublishImpactResponse.AssignmentImpact::pinnedVersionId)
                .filter(Objects::nonNull).distinct().toList();
        var safe = scopedPins(policyId, pins);
        boolean invalidPin = pins.stream().anyMatch(id -> !safe.contains(id));
        if (!invalidPin) return raw;
        var rows = raw.assignments().stream().map(a -> a.pinnedVersionId() == null || safe.contains(a.pinnedVersionId()) ? a
                : new PolicyPublishImpactResponse.AssignmentImpact(a.assignmentId(), a.revision(), a.targetScope(), a.storeId(),
                        a.bindingMode(), null, a.status(), a.effectiveFrom(), a.effectiveTo(), "PINNED_VERSION_SCOPE_UNVERIFIED")).toList();
        var warnings = new ArrayList<>(raw.warnings()); warnings.add("PINNED_VERSION_SCOPE_UNVERIFIED");
        return new PolicyPublishImpactResponse("PREVIEW_UNRESOLVED", true, raw.comparison(), raw.schedule(), rows,
                raw.totalAssignments(), raw.page(), raw.size(), warnings);
    }
    private BusinessException missing() { return new BusinessException("POLICY_NOT_FOUND", HttpStatus.NOT_FOUND); }
    private BusinessException invalid() { return new BusinessException("INVALID_QUERY_FILTER", HttpStatus.BAD_REQUEST); }
}
