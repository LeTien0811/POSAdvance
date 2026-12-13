package com.posadvance.platform.policy.api;

import com.posadvance.platform.policy.api.dto.*;
import com.posadvance.platform.policy.api.dto.PolicyCatalogModels.*;
import org.springframework.data.domain.Page;
import java.time.Instant;
import java.util.UUID;

/** Management catalog; does not authorize business execution or evaluate formulas. */
public interface PolicyQueryApi {
    Page<Definition> searchPolicyDefinitions(Search query);
    Detail getPolicyDetail(UUID policyId, UUID versionId, Instant at);
    PolicyResolutionResponse getEffectivePolicies(EffectiveQuery query);
    Lineage getPolicyLineage(EffectiveQuery query);
    Page<Version> getPolicyHistory(UUID policyId, int page, int size, Instant at);
    Page<PolicyAuditEntryResponse> getPolicyAuditTrail(PolicyAuditTrailQuery query);
    PolicyVersionProvenanceResponse getPolicyProvenance(UUID policyId, UUID versionId);
}
