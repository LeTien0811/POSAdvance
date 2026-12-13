package com.posadvance.platform.policy.api.enums;

/**
 * Immutable lifecycle status of a PolicyVersion.
 * Note: ACTIVE is an evaluated runtime state based on PUBLISHED + effective window, not a stored lifecycle state.
 */
public enum PolicyLifecycleStatus {
    DRAFT,
    PENDING_APPROVAL,
    APPROVED,
    PUBLISHED,
    REJECTED,
    RETIRED
}
