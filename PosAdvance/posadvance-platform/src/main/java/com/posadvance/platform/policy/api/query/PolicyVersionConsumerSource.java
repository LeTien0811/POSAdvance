package com.posadvance.platform.policy.api.query;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.policy.api.dto.PolicyAffectedConsumerResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import java.util.UUID;

/** Domain-owned query must scope content AND count to the authorized reader. No Policy cross-schema reads. */
public interface PolicyVersionConsumerSource {
    String domainCode();
    Page<PolicyAffectedConsumerResponse> findAuthorized(UUID policyId, UUID versionId, CurrentActorContext reader, Pageable page);
}
