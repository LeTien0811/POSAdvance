package com.posadvance.platform.policy.api.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Fixed safe metadata projection, not raw audit JSON or policy parameter values. */
public record PolicyAuditChangeSummary(String status, String bindingMode, UUID pinnedVersionId,
        Instant effectiveFrom, Instant effectiveTo, Long revision, Instant revokedAt, List<String> changedParameterKeys) {
    public PolicyAuditChangeSummary { changedParameterKeys = List.copyOf(changedParameterKeys); }
}
