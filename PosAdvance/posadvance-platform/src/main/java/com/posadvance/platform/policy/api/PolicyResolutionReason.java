package com.posadvance.platform.policy.api;

/** Reserved, origin-sealed PM-09 role metadata; consumers must never derive it from client input. */
public final class PolicyResolutionReason {
    private PolicyResolutionReason() { }
    public static final String PRIMARY_FORMULA_SOURCE = "PRIMARY_FORMULA_SOURCE";
}
