package com.posadvance.platform.policy.api.dto;

import org.springframework.data.domain.Page;
import java.time.Instant;
import java.util.*;

/** Reference metadata is not legal approval. No request accepts verifier identity or verified state. */
public final class RegulatoryProvenanceModels {
    private RegulatoryProvenanceModels() { }
    public enum VerificationStatus { UNVERIFIED, VERIFIED }
    public record RegisterSourceRequest(UUID policyId, UUID policyVersionId, Long expectedRevision, String idempotencyKey,
            String documentTitle, String publisher, String documentNumber, String sourceUrl, String documentRef,
            Instant retrievedAt, Instant effectiveFrom, Instant effectiveTo, String jurisdiction, UUID supersedesReference) { }

    public record SourceReference(UUID id, UUID policyId, UUID policyVersionId, String domainOwner,
            String documentTitle, String publisher, String documentNumber, String sourceUrl, String documentRef,
            Instant retrievedAt, Instant effectiveFrom, Instant effectiveTo, String jurisdiction,
            UUID verifiedBy, Instant verifiedAt, VerificationStatus verificationStatus, UUID supersedesReference,
            UUID registeredBy, Instant registeredAt, long policyRevisionAtRegistration, String policyHashAtRegistration,
            String registrationAuthorityEvidenceHash) { }

    /** Independent representation. No SourceReference/Version linkage or approved status is inferred. */
    public record DomainAssertion(UUID id, String ruleType, String domainOwner, String applicabilityNotes,
            String sourceSection, String evidenceStatus, String approvedInterpretationVersion, UUID createdBy, Instant createdAt) { }

    public record RegistrationResult(boolean created, boolean replayed, SourceReference source,
            List<String> diagnostics) {
        public RegistrationResult { diagnostics = List.copyOf(diagnostics); }
    }
    public record SourceCounts(long total, long unverified, long verified) { }
    public record SourceAuditDetails(UUID sourceReferenceId, String verificationStatus, String domainOwner) { }
    public record LegalReadiness(UUID policyId, UUID policyVersionId, String domainOwner, String policyVersionStatus,
            String interpretationStatus, String classification,
            String status, String storageAvailability, SourceCounts sourceCounts, List<String> blockers) {
        public LegalReadiness { blockers = List.copyOf(blockers); }
    }
    public record VerificationReadiness(UUID sourceReferenceId, VerificationStatus storedStatus,
            boolean verificationCommandAvailable, List<String> blockers) {
        public VerificationReadiness { blockers = List.copyOf(blockers); }
    }
    public record AffectedVersions(Page<PolicyVersionProvenanceResponse> directlyReferencedVersions,
            String coverage, List<String> warnings) {
        public AffectedVersions { warnings = List.copyOf(warnings); }
    }
    public record SourceImpactPreview(UUID sourceReferenceId, VerificationStatus storedVerificationStatus,
            PolicyGovernanceModels.ImpactResponse impact, List<String> warnings) {
        public SourceImpactPreview { warnings = List.copyOf(warnings); }
    }
    public record HistoricalProvenance(PolicyVersionProvenanceResponse policyProvenance,
            String structuredStorageAvailability, Page<SourceReference> sources, String readConsistency,
            String historicalDocumentEvidence, List<String> warnings) {
        public HistoricalProvenance { warnings = List.copyOf(warnings); }
    }
}
