package com.posadvance.platform.policy.api;

import com.posadvance.platform.policy.api.dto.*;
import com.posadvance.platform.policy.api.dto.PolicyGovernanceModels.*;
import org.springframework.data.domain.Page;
import java.util.UUID;

/** PM-12 management queries and transition planning; not an alternate publisher. */
public interface PolicyGovernanceApi {
    ImpactResponse previewImpact(ImpactRequest request);
    ConsumerImpact listConsumers(ConsumerQuery query);
    /** PLAN_ONLY. Does not approve, publish, retire, suspend, rebind or create a persisted schedule. */
    ReplacementPlan scheduleReplacement(ReplacementRequest request);
    Page<PolicyAuditEntryResponse> viewChangeHistory(PolicyAuditTrailQuery query);
    VersionControlReadiness getVersionControlReadiness(UUID policyId, UUID versionId);
}
