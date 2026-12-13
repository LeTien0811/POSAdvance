package com.posadvance.platform.policy.api.dto;

import com.posadvance.platform.policy.api.enums.*;
import java.time.Instant;
import java.util.UUID;

/** ENABLED is configuration state, not proof of runtime applicability. */
public record PolicyAssignmentResponse(
        UUID assignmentId, UUID policyId, UUID merchantId,
        PolicyTargetScope targetScope, UUID targetStoreId,
        PolicyBindingMode bindingMode, UUID pinnedVersionId,
        PolicyAssignmentStatus status, Instant effectiveFrom, Instant effectiveTo,
        long revision, UUID createdBy, Instant createdAt, UUID updatedBy, Instant updatedAt,
        UUID revokedBy, Instant revokedAt) { }
