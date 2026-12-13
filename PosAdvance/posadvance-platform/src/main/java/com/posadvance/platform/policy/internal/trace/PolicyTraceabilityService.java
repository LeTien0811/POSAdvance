package com.posadvance.platform.policy.internal.trace;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.policy.api.*;
import com.posadvance.platform.policy.api.dto.*;
import com.posadvance.platform.policy.api.enums.PolicyApprovalDecision;
import com.posadvance.platform.policy.api.query.*;
import com.posadvance.platform.policy.internal.application.PolicySnapshotHasher;
import com.posadvance.platform.policy.internal.integrity.PolicyEvaluationCanonicalData;
import com.posadvance.platform.policy.internal.integrity.PolicyEvaluationEvidenceHasher;
import com.posadvance.platform.policy.internal.persistence.entity.*;
import com.posadvance.platform.policy.internal.persistence.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, propagation = Propagation.REQUIRES_NEW, isolation = Isolation.REPEATABLE_READ)
public class PolicyTraceabilityService implements PolicyTraceabilityApi {
    private final PolicyDefinitionRepository definitions;
    private final PolicyVersionRepository versions;
    private final PolicyAssignmentRepository assignments;
    private final PolicyVersionParameterRepository parameters;
    private final PolicyApprovalHistoryRepository approvals;
    private final PolicyAuditTrailQueries auditQueries;
    private final PolicyTraceAccess access;
    private final PolicyTracePrivacy privacy;
    private final PolicySnapshotHasher contentHasher;
    private final PolicyEvaluationEvidenceHasher evidenceHasher;
    private final List<PolicyDecisionEvidenceSource> evidenceSources;
    private final List<PolicyVersionConsumerSource> consumerSources;

    @Override
    public Page<PolicyAuditEntryResponse> getPolicyAuditTrail(PolicyAuditTrailQuery query) {
        if (query == null || query.policyId() == null) throw invalid("INVALID_POLICY_AUDIT_QUERY");
        pagination(query.page(), query.size());
        if ((query.action() != null && (query.action().isBlank() || query.action().length() > 64))
                || (query.fromTime() != null && query.toTime() != null && !query.toTime().isAfter(query.fromTime()))) {
            throw invalid("INVALID_POLICY_AUDIT_QUERY");
        }
        var definition = policy(query.policyId());
        var actor = access.requirePolicy(definition, PolicyPermission.POLICY_AUDIT);
        if (query.versionId() != null) version(query.policyId(), query.versionId());
        if (query.assignmentId() != null) {
            var assignment = assignments.findById(query.assignmentId()).filter(a -> definition.getId().equals(a.getPolicyId())
                    && a.getMerchantId() != null && a.getMerchantId().toString().equals(actor.merchantId()))
                    .orElseThrow(() -> missing("POLICY_ASSIGNMENT_NOT_FOUND"));
            // Assignment managers are merchant-scoped by the existing PM-06 contract.
            access.requireStoreOwnership(actor, assignment.getTargetStoreId());
        }
        return auditQueries.find(query).map(event -> new PolicyAuditEntryResponse(event.getId(), event.getPolicyId(),
                event.getVersionId(), event.getAssignmentId(), event.getEventType(), event.getActorId(),
                event.getAfterData() != null && "KEYCLOAK_USER".equals(event.getAfterData().get("actorReferenceType"))
                        ? "KEYCLOAK_USER" : "LEGACY_UNVERIFIED",
                definition.getOwnerScope().name(), definition.getOwnerId(), privacy.redact(event.getReason()),
                privacy.hash(event.getBeforeData(), "contentHash"), privacy.hash(event.getAfterData(), "computedContentHash"), event.getOccurredAt(),
                privacy.summary(event.getBeforeData()), privacy.summary(event.getAfterData()), privacy.sourceProvenance(event.getAfterData())));
    }

    @Override
    public PolicyVersionProvenanceResponse getPolicyVersionProvenance(UUID policyId, UUID versionId) {
        var definition = policy(policyId);
        access.requirePolicy(definition, PolicyPermission.POLICY_AUDIT);
        var version = version(policyId, versionId);
        String computed = contentHasher.sha256(definition, version, parameters.findByVersionIdOrderByParameterKeyAsc(versionId));
        String stored = version.getContentHash();
        String contentStatus = stored == null || !stored.startsWith("sha256:") ? "MISSING" : stored.equals(computed) ? "MATCH" : "MISMATCH";
        var history = approvals.findByVersionId(versionId, PageRequest.of(0, 50,
                Sort.by(Sort.Order.desc("decidedAt"), Sort.Order.desc("id"))));
        String approvalStatus = "APPROVAL_EVIDENCE_MISSING";
        if (!history.isEmpty()) {
            var latest = history.getContent().get(0);
            approvalStatus = latest.getDecision() == PolicyApprovalDecision.APPROVED && Objects.equals(stored, latest.getApprovedContentHash())
                    ? "MATCH" : "MISMATCH";
            if (history.getNumberOfElements() > 1 && Objects.equals(latest.getDecidedAt(), history.getContent().get(1).getDecidedAt())) {
                approvalStatus = "AMBIGUOUS_APPROVAL_EVIDENCE";
            }
        }
        var publication = auditQueries.find(new PolicyAuditTrailQuery(policyId, versionId, null, null,
                "POLICY_VERSION_PUBLISHED", null, null, 0, 1));
        String fingerprint = null;
        String referenceStatus = version.getSourceReference() == null ? "NOT_PROVIDED" : "UNVERIFIED";
        if (version.getSourceReference() != null && version.getSourceReference().length() <= 4096) {
            try { fingerprint = PolicyEvaluationCanonicalData.hash(version.getSourceReference()); }
            catch (IllegalArgumentException ex) { referenceStatus = "NOT_PROJECTED_UNVERIFIED"; }
        } else if (version.getSourceReference() != null) {
            referenceStatus = "NOT_PROJECTED_UNVERIFIED";
        }
        return new PolicyVersionProvenanceResponse(policyId, versionId, version.getVersionNo(), version.getStatus().name(),
                definition.getSourcePolicyId(), version.getBasedOnSourceVersionId(), version.getParameterSchemaVersion(),
                version.getFormulaCode(), version.getFormulaVersion(), stored, computed, contentStatus, approvalStatus,
                publication.getTotalElements(), version.getSourceReference() != null, fingerprint, referenceStatus,
                version.getEffectiveFrom(), version.getEffectiveTo(), history.stream().map(a -> new PolicyApprovalTraceResponse(
                        a.getId(), a.getActorId(), a.getDecision(), a.getApprovedContentHash(), privacy.redact(a.getReason()), a.getDecidedAt())).toList(),
                history.getTotalElements() > history.getNumberOfElements());
    }

    @Override
    public PolicyDecisionExplanation explainDecision(PolicyDecisionEvidenceReference reference) {
        validateReference(reference);
        var reader = access.requireMerchant(PolicyPermission.POLICY_AUDIT);
        var sources = evidenceSources.stream().filter(s -> reference.domainCode().equals(s.domainCode())).toList();
        if (sources.isEmpty()) return unavailable(reference, "DOMAIN_EVIDENCE_PERSISTENCE_NOT_VERIFIED");
        if (sources.size() != 1) return unavailable(reference, "AMBIGUOUS_EVIDENCE_SOURCE");
        var found = sources.get(0).findAuthorized(reference, reader);
        if (found.isEmpty()) return unavailable(reference, "EVALUATION_EVIDENCE_NOT_AVAILABLE");
        var data = found.get();
        var request = data.evaluation();
        var outcome = data.outcome();
        if (!reference.equals(data.reference()) || request == null || outcome == null || request.resolutionRequest() == null
                || request.resolution() == null || request.context() == null || data.evaluationActorUserId() == null
                || data.evaluationMembershipId() == null || outcome.evidenceHash() == null) {
            return incomplete(reference, "DECISION_EXPLANATION_INCOMPLETE");
        }
        if (!Objects.equals(reader.merchantId(), Objects.toString(request.resolutionRequest().merchantId(), null))) {
            throw new BusinessException("FORBIDDEN_CROSS_TENANT", HttpStatus.FORBIDDEN);
        }
        access.requireStore(reader, request.resolutionRequest().storeId());
        var source = request.resolutionRequest();
        boolean contextMismatch = request.resolution().resolvedPolicies().stream().anyMatch(s ->
                !Objects.equals(s.merchantId(), source.merchantId()) || !Objects.equals(s.storeId(), source.storeId())
                        || !Objects.equals(s.domainOperation(), source.domainOperation()) || !Objects.equals(s.effectiveAt(), source.effectiveAt()));
        if (contextMismatch || !Objects.equals(outcome.evaluationTimestamp(), request.context().evaluationTimestamp())
                || !outcome.resolutionLineage().equals(request.resolution().lineage())) {
            return incomplete(reference, "INVALID_EVIDENCE_CONTEXT");
        }
        String factsFingerprint;
        try {
            String actual = evidenceHasher.evidenceHash(request, List.of(data.evaluationActorUserId(), data.evaluationMembershipId()),
                    outcome.decision(), outcome.ruleResults(), outcome.violations());
            factsFingerprint = evidenceHasher.factsHash(request);
            if (!actual.equals(outcome.evidenceHash()) || (outcome.verifiedFactsHash() != null
                    && !factsFingerprint.equals(outcome.verifiedFactsHash()))) {
                return incomplete(reference, "EVALUATION_EVIDENCE_HASH_MISMATCH");
            }
        } catch (IllegalArgumentException ex) {
            return incomplete(reference, "DECISION_EXPLANATION_INCOMPLETE");
        }
        // Explain stored outcomes only. Never invoke LIVE resolution, FormulaExecutor, or current Version selection.
        var trace = request.resolution().resolvedPolicies().stream().map(s -> new PolicyDecisionPolicyTrace(s.policyId(), s.versionId(),
                s.versionNo(), s.versionEffectiveTo() == null ? "BASELINE" : "TEMPORARY", s.formulaCode(), s.formulaVersion(),
                s.parameterSchemaVersion(), s.contentHash(), s.mandatory(), s.effectiveAt(), s.assignmentLineage(), s.resolutionReasons())).toList();
        var results = data.mayRevealNumericDetails() ? outcome.ruleResults() : outcome.ruleResults().stream().map(this::redactRule).toList();
        var diagnostics = outcome.verifiedFactsHash() == null
                ? List.of("HASH_MATCH_FROM_AUTHORIZED_DOMAIN_SOURCE", "FACTS_HASH_DERIVED_FROM_VERIFIED_STORED_PAYLOAD")
                : List.of("HASH_MATCH_FROM_AUTHORIZED_DOMAIN_SOURCE");
        return new PolicyDecisionExplanation("AVAILABLE", diagnostics, reference,
                outcome.decision(), outcome.evidenceHash(), factsFingerprint, outcome.evaluationTimestamp(), results, trace,
                !data.mayRevealNumericDetails(), "BUSINESS_EFFECT_NOT_ASSERTED");
    }

    @Override
    public PolicyAffectedConsumersResponse findAffectedConsumers(UUID policyId, UUID versionId, String domainCode, int page, int size) {
        pagination(page, size);
        if (domainCode == null || domainCode.isBlank() || domainCode.length() > 64) throw invalid("INVALID_EVIDENCE_REFERENCE");
        var definition = policy(policyId);
        var reader = access.requirePolicy(definition, PolicyPermission.POLICY_AUDIT);
        version(policyId, versionId);
        var sources = consumerSources.stream().filter(s -> Objects.equals(domainCode, s.domainCode())).toList();
        if (sources.size() != 1) return new PolicyAffectedConsumersResponse("NOT_AVAILABLE",
                sources.isEmpty() ? "DOMAIN_EVIDENCE_PERSISTENCE_NOT_VERIFIED" : "AMBIGUOUS_EVIDENCE_SOURCE", List.of(), null, page, size);
        var result = sources.get(0).findAuthorized(policyId, versionId, reader, PageRequest.of(page, size));
        Set<UUID> checkedStores = new HashSet<>();
        for (var document : result.getContent()) {
            if (document.merchantId() == null || !document.merchantId().toString().equals(reader.merchantId())
                    || document.reference() == null || !domainCode.equals(document.reference().domainCode())) {
                throw new BusinessException("FORBIDDEN_CROSS_TENANT", HttpStatus.FORBIDDEN);
            }
            if (document.storeId() != null && checkedStores.add(document.storeId())) access.requireStore(reader, document.storeId());
        }
        return new PolicyAffectedConsumersResponse("AVAILABLE", null, result.getContent(), result.getTotalElements(), page, size);
    }

    private PolicyRuleEvaluationResult redactRule(PolicyRuleEvaluationResult rule) {
        var policies = rule.policies().stream().map(a -> new PolicyAtomicEvaluationResult(a.policyId(), a.policyVersionId(), a.ruleTypeCode(),
                a.parameterSchemaVersion(), a.formulaCode(), a.formulaVersion(), a.contentHash(), a.mandatory(), a.required(), a.decision(),
                Map.of(), a.violations().stream().map(this::redactViolation).toList(), a.resolutionLineage())).toList();
        return new PolicyRuleEvaluationResult(rule.ruleTypeCode(), rule.decision(), policies,
                rule.violations().stream().map(this::redactViolation).toList());
    }

    private PolicyEvaluationViolation redactViolation(PolicyEvaluationViolation violation) {
        return new PolicyEvaluationViolation(violation.ruleCode(), violation.field(), "Stored policy decision detail redacted", null, null);
    }

    private PolicyDefinition policy(UUID id) {
        if (id == null) throw invalid("POLICY_NOT_FOUND");
        return definitions.findById(id).orElseThrow(() -> missing("POLICY_NOT_FOUND"));
    }

    private PolicyVersion version(UUID policyId, UUID versionId) {
        if (versionId == null) throw invalid("POLICY_VERSION_NOT_FOUND");
        return versions.findById(versionId).filter(v -> policyId.equals(v.getPolicyId())).orElseThrow(() -> missing("POLICY_VERSION_NOT_FOUND"));
    }

    private void pagination(int page, int size) {
        if (page < 0 || size < 1 || size > 200 || (long) page * size > Integer.MAX_VALUE) throw invalid("INVALID_PAGINATION");
    }

    private void validateReference(PolicyDecisionEvidenceReference ref) {
        if (ref == null || ref.domainCode() == null || ref.domainCode().isBlank() || ref.domainCode().length() > 64
                || ref.documentId() == null || ref.documentId().isBlank() || ref.documentId().length() > 128
                || ref.evidenceId() == null || ref.evidenceId().isBlank() || ref.evidenceId().length() > 128) throw invalid("INVALID_EVIDENCE_REFERENCE");
    }

    private PolicyDecisionExplanation unavailable(PolicyDecisionEvidenceReference ref, String code) {
        return new PolicyDecisionExplanation("NOT_AVAILABLE", List.of(code), ref, null, null, null, null, List.of(), List.of(), true, "NOT_VERIFIED");
    }

    private PolicyDecisionExplanation incomplete(PolicyDecisionEvidenceReference ref, String code) {
        return new PolicyDecisionExplanation("INCOMPLETE", List.of(code), ref, null, null, null, null, List.of(), List.of(), true, "NOT_VERIFIED");
    }

    private BusinessException missing(String code) { return new BusinessException(code, HttpStatus.NOT_FOUND); }
    private BusinessException invalid(String code) { return new BusinessException(code, HttpStatus.BAD_REQUEST); }
}
