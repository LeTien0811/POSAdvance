package com.posadvance.platform.policy.api.query;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.policy.api.dto.*;
import java.util.Optional;

/** Consumer-owned read port. Domain implementation MUST query persisted evidence within actual
 * tenant/Store/document permissions, authorize the reader and decide numeric-field visibility.
 * It must not evaluate current policies or return a client-provided payload as persisted authority.
 */
public interface PolicyDecisionEvidenceSource {
    String domainCode();
    Optional<PolicyDecisionEvidence> findAuthorized(PolicyDecisionEvidenceReference reference, CurrentActorContext reader);
}
