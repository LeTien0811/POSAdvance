package com.posadvance.platform.policy.api.dto;

import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.UUID;

public record PolicyAuditTrailQuery(@NotNull UUID policyId, UUID versionId, UUID assignmentId, UUID actorId,
        String action, Instant fromTime, Instant toTime, @PositiveOrZero int page, @Min(1) @Max(200) int size) { }
