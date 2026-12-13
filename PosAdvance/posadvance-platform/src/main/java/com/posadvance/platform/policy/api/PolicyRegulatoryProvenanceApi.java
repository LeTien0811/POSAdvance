package com.posadvance.platform.policy.api;

import com.posadvance.platform.policy.api.dto.RegulatoryProvenanceModels.*;
import org.springframework.data.domain.Page;
import java.util.UUID;

/** Internal Java API; not an alternate verifier, legal interpreter or publisher. */
public interface PolicyRegulatoryProvenanceApi {
    RegistrationResult registerSourceReference(RegisterSourceRequest request);
    SourceReference getSourceReference(UUID policyId, UUID policyVersionId, UUID sourceReferenceId);
    Page<SourceReference> listPolicyVersionSources(UUID policyId, UUID policyVersionId, int page, int size);
    Page<DomainAssertion> getDomainAssertions(String ruleTypeCode, int page, int size);
    VerificationReadiness getVerificationReadiness(UUID policyId, UUID policyVersionId, UUID sourceReferenceId);
    LegalReadiness checkLegalPublicationReadiness(UUID policyId, UUID policyVersionId);
    AffectedVersions listAffectedPolicyVersions(UUID policyId, UUID policyVersionId, UUID sourceReferenceId, int page, int size);
    SourceImpactPreview previewSourceImpact(UUID policyId, UUID policyVersionId, UUID sourceReferenceId,
            com.posadvance.platform.policy.api.dto.PolicyGovernanceModels.ImpactRequest request);
    HistoricalProvenance getHistoricalProvenance(UUID policyId, UUID policyVersionId, int page, int size);
}
