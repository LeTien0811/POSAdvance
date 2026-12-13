package com.posadvance.platform.policy.api.query;

import com.posadvance.platform.common.context.CurrentActorContext;
import java.util.UUID;

/** Domain-owned authorization port proposal. No implementations/grants are supplied by Policy.
 * An adapter requires Owner approval of actual domain permissions. POLICY_MANAGE/APPROVE alone is NOT proof.
 * This port does not confer legal verification or interpretation-approval authority.
 * Implementations must make read-only local authorization decisions: no network/provider calls, business writes or events.
 */
public interface PolicyDomainProvenanceAuthority {
    enum Operation { REGISTER_UNVERIFIED_SOURCE, READ_DOMAIN_ASSERTIONS }
    record Target(String domainOwner, String ruleTypeCode, UUID policyId, UUID policyVersionId) { }
    record Decision(boolean allowed, String keycloakUserId, String membershipId, String merchantId,
            Operation operation, Target target, String authorityEvidenceReference) { }
    String domainOwner();
    Decision authorize(CurrentActorContext authenticatedActor, Operation operation, Target target);
}
