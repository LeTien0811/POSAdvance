package com.posadvance.platform.policy.api.enums;

import com.posadvance.platform.common.enums.StringEnum;

/**
 * Kind of Policy:
 * - CONSTRAINT: Business invariant / limits (e.g. discount cap, turnover
 * threshold).
 * - CALCULATION: Formula-driven evaluation (e.g. tax, rounding, pricing rule).
 * - VALIDATION: Pre-transaction facts validation.
 */
public enum PolicyKind implements StringEnum {
    CONSTRAINT,
    CALCULATION,
    VALIDATION

}
