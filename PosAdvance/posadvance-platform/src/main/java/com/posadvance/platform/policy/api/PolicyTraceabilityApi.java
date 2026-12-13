package com.posadvance.platform.policy.api;

import com.posadvance.platform.policy.api.dto.*;
import org.springframework.data.domain.Page;
import java.util.UUID;

public interface PolicyTraceabilityApi {
    Page<PolicyAuditEntryResponse> getPolicyAuditTrail(PolicyAuditTrailQuery query);
    PolicyVersionProvenanceResponse getPolicyVersionProvenance(UUID policyId, UUID versionId);
    PolicyDecisionExplanation explainDecision(PolicyDecisionEvidenceReference reference);
    PolicyAffectedConsumersResponse findAffectedConsumers(UUID policyId, UUID versionId, String domainCode, int page, int size);
}
