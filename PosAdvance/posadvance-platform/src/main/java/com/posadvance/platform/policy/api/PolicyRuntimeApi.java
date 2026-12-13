package com.posadvance.platform.policy.api;

import com.posadvance.platform.policy.api.dto.PolicyRuntimeRequest;
import com.posadvance.platform.policy.api.dto.PolicyRuntimeResponse;

/** Synchronous Java-only integration. Calling domain MUST authorize its action and supply verified facts,
 * classification and required/mandatory manifest. Policy verifies actor/tenant/Store, not domain ownership.
 * No HTTP binding, no simulation/replay, no business posting or automatic optional-rule fallback.
 * Critical consumers must reject UNRESOLVED; NOT_APPLICABLE is usable only under a verified optional-rule contract.
 */
public interface PolicyRuntimeApi {
    PolicyRuntimeResponse resolveAndEvaluate(PolicyRuntimeRequest request);
}
