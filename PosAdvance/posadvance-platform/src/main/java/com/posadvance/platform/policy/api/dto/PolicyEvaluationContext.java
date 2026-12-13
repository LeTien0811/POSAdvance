package com.posadvance.platform.policy.api.dto;

import jakarta.validation.constraints.NotNull;
import java.math.RoundingMode;
import java.time.Instant;

/** Timestamp is supplied by the domain. No wall-clock/default currency rounding enters evaluation. */
public record PolicyEvaluationContext(@NotNull Instant evaluationTimestamp, Integer scale, RoundingMode roundingMode) { }
