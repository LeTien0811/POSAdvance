package com.posadvance.platform.policy.api.dto;

import jakarta.validation.constraints.*;
import java.time.Instant;

/** Replaces the complete effective window; null effectiveTo means unbounded. */
public record UpdatePolicyAssignmentRequest(
        @NotNull @PositiveOrZero Long expectedRevision,
        @NotNull Instant effectiveFrom,
        Instant effectiveTo,
        @NotBlank @Size(max = 2000) String reason) { }
