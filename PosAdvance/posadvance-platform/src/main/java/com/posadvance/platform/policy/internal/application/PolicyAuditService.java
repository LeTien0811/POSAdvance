package com.posadvance.platform.policy.internal.application;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.util.UUID;

/** Compatibility facade; all inserts pass through the same mandatory writer. */
@Component
@RequiredArgsConstructor
public class PolicyAuditService {
    private final PolicyAuditWriter writer;

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(UUID policyId, UUID versionId, UUID actorId, String event, String reason) {
        writer.record(policyId, versionId, actorId, event, reason);
    }
}
