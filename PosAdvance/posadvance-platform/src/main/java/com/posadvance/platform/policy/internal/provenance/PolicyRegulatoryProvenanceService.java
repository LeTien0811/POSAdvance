package com.posadvance.platform.policy.internal.provenance;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.policy.api.*;
import com.posadvance.platform.policy.api.dto.RegulatoryProvenanceModels.*;
import com.posadvance.platform.policy.api.enums.*;
import com.posadvance.platform.policy.api.query.PolicyDomainProvenanceAuthority;
import com.posadvance.platform.policy.internal.application.*;
import com.posadvance.platform.policy.internal.integrity.PolicyEvaluationCanonicalData;
import com.posadvance.platform.policy.internal.persistence.entity.*;
import com.posadvance.platform.policy.internal.persistence.repository.*;
import com.posadvance.platform.policy.internal.registry.PolicyRuleRegistry;
import com.posadvance.platform.policy.internal.trace.PolicyTraceAccess;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.net.URI;
import java.time.Instant;
import java.util.*;

/** Source metadata governance only; never verifies law or silently changes an approved/published policy. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, propagation = Propagation.REQUIRES_NEW, isolation = Isolation.REPEATABLE_READ)
public class PolicyRegulatoryProvenanceService implements PolicyRegulatoryProvenanceApi {
    private final PolicyTraceAccess access;
    private final PolicyDefinitionRepository definitions;
    private final PolicyVersionRepository versions;
    private final PolicyVersionParameterRepository parameters;
    private final PolicyRuleRegistry registry;
    private final PolicySnapshotHasher hasher;
    private final EntityManager entityManager;
    private final PolicyRegulatoryProvenanceStore store;
    private final PolicyAuditWriter audit;
    private final PolicyTraceabilityApi traceability;
    private final PolicyGovernanceApi governance;
    private final List<PolicyDomainProvenanceAuthority> domainAuthorities;

    private record Owned(CurrentActorContext actor, PolicyDefinition definition, PolicyVersion version) { }

    @Override
    @Transactional(readOnly = false, propagation = Propagation.REQUIRES_NEW, isolation = Isolation.REPEATABLE_READ)
    public RegistrationResult registerSourceReference(RegisterSourceRequest q) {
        if (q == null) throw invalid("INVALID_SOURCE_REFERENCE");
        var owned = owned(q.policyId(), q.policyVersionId(), false);
        validate(q);
        if (!registry.isRegistered(owned.definition().getRuleTypeCode())) throw invalid("UNKNOWN_RULE_TYPE");
        var domain = registry.require(owned.definition().getRuleTypeCode()).domain().name();
        var target = new PolicyDomainProvenanceAuthority.Target(domain, owned.definition().getRuleTypeCode(), q.policyId(), q.policyVersionId());
        var decision = authority(owned.actor(), PolicyDomainProvenanceAuthority.Operation.REGISTER_UNVERIFIED_SOURCE, target);
        owned = owned(q.policyId(), q.policyVersionId(), true);
        if (!decision.membershipId().equals(owned.actor().membershipId()) || !decision.keycloakUserId().equals(owned.actor().keycloakUserId())
                || !decision.merchantId().equals(owned.actor().merchantId())
                || !target.ruleTypeCode().equals(owned.definition().getRuleTypeCode())
                || !domain.equals(registry.require(owned.definition().getRuleTypeCode()).domain().name()))
            throw forbidden("DOMAIN_PROVENANCE_AUTHORITY_UNVERIFIED");
        requireStorage();
        UUID merchant = UUID.fromString(owned.actor().merchantId());
        UUID actor = actorId(owned.actor());
        String intent = PolicyEvaluationCanonicalData.hash(Arrays.asList("PM15_SOURCE_REGISTRATION_V1", merchant, actor, domain, q));
        var replay = store.findReplay(merchant, q.idempotencyKey());
        if (replay.isPresent()) {
            if (!intent.equals(replay.get().intentHash())) throw conflict("SOURCE_IDEMPOTENCY_CONFLICT");
            return new RegistrationResult(false, true, replay.get().source(), List.of("STORED_REFERENCE_REPLAY_NOT_A_VERIFICATION_ACTION"));
        }
        var v = owned.version();
        if (q.expectedRevision() != v.getRevision()) throw conflict("CONFLICT_VERSION_REVISION");
        if (v.getStatus() != PolicyLifecycleStatus.DRAFT) throw conflict("SOURCE_REGISTRATION_REQUIRES_DRAFT_VERSION");
        String snapshot = hash(owned);
        var source = new SourceReference(UUID.randomUUID(), q.policyId(), q.policyVersionId(), domain,
                q.documentTitle(), q.publisher(), q.documentNumber(), q.sourceUrl(), q.documentRef(), q.retrievedAt(),
                q.effectiveFrom(), q.effectiveTo(), q.jurisdiction(), null, null, VerificationStatus.UNVERIFIED, null,
                actor, Instant.now(), v.getRevision(), snapshot,
                PolicyEvaluationCanonicalData.hash(Arrays.asList("DOMAIN_REGISTRATION_AUTHORITY_V1", decision.authorityEvidenceReference())));
        store.insert(merchant, source, q.idempotencyKey(), intent);
        audit.record(q.policyId(), q.policyVersionId(), actor, "POLICY_SOURCE_REFERENCE_REGISTERED", "Registered UNVERIFIED reference metadata", null,
                Map.of("sourceReferenceId", source.id(), "verificationStatus", "UNVERIFIED", "domainOwner", domain,
                        "registrationAuthorityEvidenceHash", source.registrationAuthorityEvidenceHash()));
        var persisted = store.get(merchant, q.policyId(), q.policyVersionId(), source.id())
                .orElseThrow(() -> new IllegalStateException("SOURCE_REGISTRATION_NOT_PERSISTED"));
        return new RegistrationResult(true, false, persisted, List.of("REFERENCE_METADATA_NOT_LEGAL_APPROVAL", "VERSION_LINK_IS_PROVISIONAL_UNVERIFIED_METADATA"));
    }

    @Override
    public SourceReference getSourceReference(UUID policyId, UUID versionId, UUID sourceId) {
        var owned = owned(policyId, versionId, false); requireStorage();
        if (sourceId == null) throw invalid("SOURCE_REFERENCE_NOT_FOUND");
        return store.get(UUID.fromString(owned.actor().merchantId()), policyId, versionId, sourceId).orElseThrow(this::sourceMissing);
    }

    @Override
    public Page<SourceReference> listPolicyVersionSources(UUID policyId, UUID versionId, int page, int size) {
        var owned = owned(policyId, versionId, false);
        var pageable = paging(page, size); requireStorage();
        UUID merchant = UUID.fromString(owned.actor().merchantId());
        return new PageImpl<>(store.list(merchant, policyId, versionId, pageable.getOffset(), size), pageable,
                store.counts(merchant, policyId, versionId).total());
    }

    @Override
    public Page<DomainAssertion> getDomainAssertions(String ruleTypeCode, int page, int size) {
        var actor = access.requireMerchant(PolicyPermission.POLICY_SOURCE_MANAGEMENT);
        var pageable = paging(page, size).withSort(Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
        if (ruleTypeCode == null || !registry.isRegistered(ruleTypeCode)) throw invalid("UNKNOWN_RULE_TYPE");
        var domain = registry.require(ruleTypeCode).domain().name();
        authority(actor, PolicyDomainProvenanceAuthority.Operation.READ_DOMAIN_ASSERTIONS,
                new PolicyDomainProvenanceAuthority.Target(domain, ruleTypeCode, null, null));
        requireStorage(); UUID merchant = UUID.fromString(actor.merchantId());
        return new PageImpl<>(store.assertions(merchant, domain, ruleTypeCode, pageable.getOffset(), size), pageable,
                store.assertionCount(merchant, domain, ruleTypeCode));
    }

    @Override
    public VerificationReadiness getVerificationReadiness(UUID policyId, UUID versionId, UUID sourceId) {
        var source = getSourceReference(policyId, versionId, sourceId);
        return new VerificationReadiness(source.id(), source.verificationStatus(), false,
                List.of("DOMAIN_VERIFIER_AUTHORIZATION_NOT_DEFINED", "SOURCE_VERIFICATION_WORKFLOW_NOT_DEFINED",
                        "SOURCE_VERIFICATION_AUDIT_ACTION_NOT_DEFINED", "REGISTRATION_AUTHORITY_IS_NOT_VERIFICATION_AUTHORITY"));
    }

    @Override
    public LegalReadiness checkLegalPublicationReadiness(UUID policyId, UUID versionId) {
        var owned = owned(policyId, versionId, false);
        String domain = registry.isRegistered(owned.definition().getRuleTypeCode())
                ? registry.require(owned.definition().getRuleTypeCode()).domain().name() : null;
        boolean installed = store.available();
        var counts = installed ? store.counts(UUID.fromString(owned.actor().merchantId()), policyId, versionId) : null;
        var blockers = new ArrayList<>(List.of("LEGAL_CLASSIFICATION_NOT_DEFINED", "DOMAIN_VERIFIER_AUTHORIZATION_NOT_DEFINED",
                "DOMAIN_ASSERTION_SOURCE_VERSION_LINK_NOT_DEFINED", "LEGAL_SOURCE_APPROVAL_MANIFEST_NOT_DEFINED",
                "LEGAL_PUBLICATION_GATE_INTEGRATION_BLOCKED"));
        if (domain == null) blockers.add("UNKNOWN_RULE_TYPE");
        if (!installed) blockers.add("PROVENANCE_STORAGE_NOT_READY");
        else if (counts.total() == 0) blockers.add("NO_STRUCTURED_SOURCE_REFERENCE");
        else if (counts.verified() == 0) blockers.add("NO_VERIFIED_SOURCE_REFERENCE");
        return new LegalReadiness(policyId, versionId, domain, owned.version().getStatus().name(),
                "SOURCE_ASSERTION_LINK_CONTRACT_UNDEFINED", "UNKNOWN", "NOT_READY",
                installed ? "TABLES_PRESENT_NOT_SCHEMA_VERIFIED" : "NOT_INSTALLED", counts, blockers);
    }

    @Override
    public AffectedVersions listAffectedPolicyVersions(UUID policyId, UUID versionId, UUID sourceId, int page, int size) {
        getSourceReference(policyId, versionId, sourceId);
        var pageable = paging(page, size).withSort(Sort.by(Sort.Order.desc("versionNo"), Sort.Order.desc("versionId")));
        // SourceReference explicitly belongs to ONE Version. Do not infer shared legal-document identity from URL/title.
        var content = page == 0 ? List.of(traceability.getPolicyVersionProvenance(policyId, versionId))
                : List.<com.posadvance.platform.policy.api.dto.PolicyVersionProvenanceResponse>of();
        return new AffectedVersions(new PageImpl<>(content, pageable, 1), "DIRECT_STORED_VERSION_REFERENCE_ONLY",
                List.of("NO_TRANSITIVE_LEGAL_DOCUMENT_IMPACT_INFERRED", "NO_HISTORICAL_BUSINESS_DOCUMENT_COUNT_ASSERTED",
                        "USE_PM12_FOR_AUTHORIZED_POLICY_IMPACT_REVIEW"));
    }

    @Override
    public HistoricalProvenance getHistoricalProvenance(UUID policyId, UUID versionId, int page, int size) {
        var owned = owned(policyId, versionId, false); var pageable = paging(page, size);
        String currentHash = hash(owned);
        var legacy = traceability.getPolicyVersionProvenance(policyId, versionId);
        boolean installed = store.available();
        Page<SourceReference> sources = null;
        if (installed) {
            UUID merchant = UUID.fromString(owned.actor().merchantId());
            sources = new PageImpl<>(store.list(merchant, policyId, versionId, pageable.getOffset(), size), pageable,
                    store.counts(merchant, policyId, versionId).total());
        }
        String consistency = currentHash.equals(legacy.computedContentHash()) && owned.version().getStatus().name().equals(legacy.status())
                ? "READ_METADATA_COMPARABLE_NOT_PROOF_OF_HISTORICAL_USE" : "INCONSISTENT_READ_BOUNDARY";
        return new HistoricalProvenance(legacy, installed ? "TABLES_PRESENT_NOT_SCHEMA_VERIFIED" : "NOT_INSTALLED", sources,
                consistency, "NOT_VERIFIED", List.of("LEGACY_SOURCE_REFERENCE_TEXT_IS_NOT_STRUCTURED_LEGAL_EVIDENCE",
                        "PM11_USES_INDEPENDENT_READ_TRANSACTION", "SOURCE_REGISTRATION_IS_NOT_LEGAL_VERIFICATION",
                        "NO_ORDER_INVOICE_STOCK_HISTORY_REWRITTEN", "NO_PROOF_OF_REFERENCES_USED_BY_A_HISTORICAL_DOCUMENT"));
    }

    @Override
    public SourceImpactPreview previewSourceImpact(UUID policyId, UUID versionId, UUID sourceId,
            com.posadvance.platform.policy.api.dto.PolicyGovernanceModels.ImpactRequest q) {
        var source = getSourceReference(policyId, versionId, sourceId);
        if (q == null || !policyId.equals(q.policyId())) throw invalid("INVALID_QUERY_FILTER");
        boolean current = versionId.equals(q.sourceVersionId());
        boolean candidate = q.publishPreview() != null && q.publishPreview().comparison() != null
                && versionId.equals(q.publishPreview().comparison().getCandidateVersionId());
        if (!current && !candidate) throw invalid("SOURCE_REFERENCE_VERSION_MISMATCH");
        return new SourceImpactPreview(source.id(), source.verificationStatus(), governance.previewImpact(q),
                List.of("IMPACT_IS_NOT_SOURCE_OR_LEGAL_VERIFICATION", "GOVERNANCE_PREVIEW_HAS_INDEPENDENT_READ_TRANSACTION"));
    }

    private Owned owned(UUID policyId, UUID versionId, boolean lock) {
        var actor = access.requireMerchant(PolicyPermission.POLICY_SOURCE_MANAGEMENT);
        if (policyId == null || versionId == null) throw invalid("POLICY_NOT_FOUND");
        var d = definitions.findById(policyId).filter(p -> p.getOwnerScope() == PolicyOwnerScope.MERCHANT
                && UUID.fromString(actor.merchantId()).equals(p.getOwnerId())).orElseThrow(this::policyMissing);
        if (lock) {
            d = definitions.findByIdWithLock(policyId).filter(p -> p.getOwnerScope() == PolicyOwnerScope.MERCHANT
                    && UUID.fromString(actor.merchantId()).equals(p.getOwnerId())).orElseThrow(this::policyMissing);
        }
        var v = versions.findById(versionId).filter(p -> policyId.equals(p.getPolicyId())).orElseThrow(this::policyMissing);
        if (lock) entityManager.lock(v, LockModeType.PESSIMISTIC_WRITE); // Definition -> Version, never reverse.
        return new Owned(actor, d, v);
    }

    private PolicyDomainProvenanceAuthority.Decision authority(CurrentActorContext actor,
            PolicyDomainProvenanceAuthority.Operation operation, PolicyDomainProvenanceAuthority.Target target) {
        final List<PolicyDomainProvenanceAuthority> providers;
        try { providers = domainAuthorities.stream().filter(p -> target.domainOwner().equals(p.domainOwner())).toList(); }
        catch (RuntimeException ex) { throw forbidden("DOMAIN_PROVENANCE_AUTHORITY_UNVERIFIED"); }
        if (providers.size() != 1) throw forbidden(providers.isEmpty() ? "DOMAIN_PROVENANCE_AUTHORITY_NOT_AVAILABLE" : "AMBIGUOUS_DOMAIN_PROVENANCE_AUTHORITY");
        final PolicyDomainProvenanceAuthority.Decision result;
        try { result = providers.getFirst().authorize(actor, operation, target); }
        catch (RuntimeException ex) { throw forbidden("DOMAIN_PROVENANCE_AUTHORITY_UNVERIFIED"); }
        if (result == null || !result.allowed() || !actor.keycloakUserId().equals(result.keycloakUserId())
                || !actor.membershipId().equals(result.membershipId()) || !actor.merchantId().equals(result.merchantId())
                || result.operation() != operation || !target.equals(result.target()) || result.authorityEvidenceReference() == null
                || result.authorityEvidenceReference().isBlank() || result.authorityEvidenceReference().length() > 256)
            throw forbidden("DOMAIN_PROVENANCE_AUTHORITY_UNVERIFIED");
        return result;
    }
    private String hash(Owned owned) { return hasher.sha256(owned.definition(), owned.version(), parameters.findByVersionIdOrderByParameterKeyAsc(owned.version().getId())); }
    private UUID actorId(CurrentActorContext actor) {
        try { return UUID.fromString(actor.keycloakUserId()); }
        catch (IllegalArgumentException ex) { throw forbidden("INVALID_POLICY_AUDIT_ACTOR"); }
    }
    private void requireStorage() { if (!store.available()) throw new BusinessException("PROVENANCE_STORAGE_NOT_READY", HttpStatus.SERVICE_UNAVAILABLE); }
    private PageRequest paging(int page, int size) {
        if (page < 0 || size < 1 || size > 200 || (long) page * size > 100000) throw invalid("INVALID_QUERY_FILTER");
        return PageRequest.of(page, size, Sort.by(Sort.Order.desc("registeredAt"), Sort.Order.desc("id")));
    }
    private void validate(RegisterSourceRequest q) {
        if (q.expectedRevision() == null || q.expectedRevision() < 0) throw invalid("CONFLICT_VERSION_REVISION");
        text(q.idempotencyKey(), 128, true); text(q.documentTitle(), 500, true); text(q.publisher(), 300, true);
        text(q.documentNumber(), 200, false); text(q.sourceUrl(), 2048, false); text(q.documentRef(), 500, false); text(q.jurisdiction(), 128, true);
        if (q.sourceUrl() == null && q.documentRef() == null) throw invalid("SOURCE_LOCATOR_REQUIRED");
        if (q.sourceUrl() != null) {
            try {
                var uri = URI.create(q.sourceUrl());
                if (uri.getScheme() == null || !Set.of("http", "https").contains(uri.getScheme().toLowerCase(Locale.ROOT))
                        || uri.getHost() == null || uri.getRawUserInfo() != null)
                    throw invalid("INVALID_SOURCE_URL");
            } catch (IllegalArgumentException ex) { throw invalid("INVALID_SOURCE_URL"); }
        }
        if (q.retrievedAt() == null || q.retrievedAt().isAfter(Instant.now())) throw invalid("INVALID_SOURCE_RETRIEVAL_TIME");
        if (q.effectiveFrom() != null && q.effectiveTo() != null && !q.effectiveTo().isAfter(q.effectiveFrom())) throw invalid("INVALID_SOURCE_EFFECTIVE_PERIOD");
        if (q.supersedesReference() != null) throw conflict("SOURCE_SUPERSESSION_WORKFLOW_NOT_DEFINED");
        try { PolicyEvaluationCanonicalData.hash(q); }
        catch (IllegalArgumentException ex) { throw invalid("INVALID_SOURCE_REFERENCE"); }
    }
    private void text(String value, int max, boolean required) {
        if (value == null && !required) return;
        if (value == null || value.isBlank() || value.length() > max || !value.equals(value.trim()) || value.chars().anyMatch(Character::isISOControl))
            throw invalid("INVALID_SOURCE_REFERENCE");
    }
    private BusinessException policyMissing() { return new BusinessException("POLICY_NOT_FOUND", HttpStatus.NOT_FOUND); }
    private BusinessException sourceMissing() { return new BusinessException("SOURCE_REFERENCE_NOT_FOUND", HttpStatus.NOT_FOUND); }
    private BusinessException forbidden(String code) { return new BusinessException(code, HttpStatus.FORBIDDEN); }
    private BusinessException conflict(String code) { return new BusinessException(code, HttpStatus.CONFLICT); }
    private BusinessException invalid(String code) { return new BusinessException(code, HttpStatus.BAD_REQUEST); }
}
